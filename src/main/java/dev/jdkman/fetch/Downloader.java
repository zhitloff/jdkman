package dev.jdkman.fetch;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Streams a file to disk, verifies it and atomically moves it into place.
 *
 * <p>The configured request timeout is an idle timeout: it bounds the wait for
 * the first response byte and the longest pause while the body is streaming.
 * It does not cap the total transfer time, so large archives still download on
 * slow connections.</p>
 */
public final class Downloader {

    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long PROGRESS_INTERVAL_NANOS = 150_000_000L;

    private final HttpClient client;
    private final String userAgent;
    private final Duration requestTimeout;
    private final int maxAttempts;
    private final Duration retryDelay;
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "jdkman-download-watchdog");
        thread.setDaemon(true);
        return thread;
    });

    public Downloader(HttpClient client, String userAgent) {
        this(client, userAgent, Duration.ofSeconds(60), 3, Duration.ofMillis(500));
    }

    public Downloader(
            HttpClient client,
            String userAgent,
            Duration requestTimeout,
            int maxAttempts,
            Duration retryDelay) {
        this.client = Objects.requireNonNull(client, "client");
        this.userAgent = userAgent == null || userAgent.isBlank() ? "jdkman/dev" : userAgent;
        this.requestTimeout = requestTimeout == null ? Duration.ofSeconds(60) : requestTimeout;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryDelay = retryDelay == null ? Duration.ofMillis(500) : retryDelay;
    }

    public DownloadResult download(
            URI uri,
            Path destination,
            ChecksumSpec checksum,
            long expectedSize,
            CancellationToken token,
            ProgressListener listener) throws IOException {

        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(destination, "destination");

        ChecksumSpec expected = checksum == null ? ChecksumSpec.none() : checksum;
        CancellationToken cancellation = token == null ? new CancellationToken() : token;
        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        long knownSize = Math.max(0, expectedSize);

        IOException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            cancellation.throwIfCancelled();
            try {
                return downloadOnce(uri, destination, expected, knownSize, cancellation, progress);
            } catch (ChecksumMismatchException | SizeMismatchException e) {
                throw e;
            } catch (FetchException e) {
                last = e;
                if (!e.retryable()) {
                    throw e;
                }
            } catch (IOException e) {
                last = e;
            }

            if (attempt < maxAttempts) {
                sleep(retryDelay.multipliedBy(attempt));
            }
        }

        throw last == null ? new FetchException("download failed", false) : last;
    }

    private DownloadResult downloadOnce(
            URI uri,
            Path destination,
            ChecksumSpec checksum,
            long expectedSize,
            CancellationToken token,
            ProgressListener progress) throws IOException {

        Path target = destination.toAbsolutePath();
        Path part = target.resolveSibling(target.getFileName().toString() + ".part");
        boolean completed = false;

        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            HttpRequest request = HttpRequest.newBuilder(uri)
                    .GET()
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/octet-stream")
                    .build();

            HttpResponse<InputStream> response = send(request);
            int status = response.statusCode();
            if (status != 200) {
                String body = readLimited(response.body(), 1024);
                boolean retryable = status == 429 || status >= 500;
                String detail = body.isBlank() ? "" : ": " + body;
                throw new FetchException("HTTP " + status + detail, retryable);
            }

            long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (expectedSize > 0 && contentLength >= 0 && contentLength != expectedSize) {
                throw new SizeMismatchException(contentLength, expectedSize);
            }
            long total = contentLength > 0 ? contentLength : expectedSize;

            String algorithm = checksum.present() && !checksum.algorithm().isEmpty()
                    ? checksum.algorithm()
                    : "sha256";
            MessageDigest digest = Checksum.newDigest(algorithm);
            String filename = target.getFileName().toString();

            long done = 0;
            long lastReport = 0;
            progress.onProgress(new ProgressEvent("download", 0, total, filename));

            try (InputStream in = new IdleTimeoutInputStream(
                            response.body(), watchdog, requestTimeout.toMillis());
                    OutputStream out = Files.newOutputStream(
                            part,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE)) {

                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    token.throwIfCancelled();

                    if (expectedSize > 0 && done + read > expectedSize) {
                        throw new SizeMismatchException(done + read, expectedSize);
                    }

                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    done += read;

                    long now = System.nanoTime();
                    if (now - lastReport >= PROGRESS_INTERVAL_NANOS || (total > 0 && done >= total)) {
                        lastReport = now;
                        progress.onProgress(new ProgressEvent("download", done, total, null));
                    }
                }
            }

            progress.onProgress(new ProgressEvent("verify", done, done, "Verifying checksum"));
            String actual = HexFormat.of().formatHex(digest.digest());
            if (checksum.present() && !actual.equalsIgnoreCase(checksum.value())) {
                throw new ChecksumMismatchException(checksum.value(), actual);
            }
            if (contentLength >= 0 && done != contentLength) {
                throw new SizeMismatchException(done, contentLength);
            }
            if (expectedSize > 0 && done != expectedSize) {
                throw new SizeMismatchException(done, expectedSize);
            }

            moveAtomic(part, target);
            completed = true;
            progress.onProgress(new ProgressEvent("done", done, done, filename));
            return new DownloadResult(algorithm, actual, done);
        } catch (CancellationException e) {
            throw e;
        } finally {
            if (!completed) {
                try {
                    Files.deleteIfExists(part);
                } catch (IOException ignored) {
                    // Best effort; the caller may retry or clean the directory.
                }
            }
        }
    }

    private HttpResponse<InputStream> send(HttpRequest request) throws IOException {
        CompletableFuture<HttpResponse<InputStream>> future =
                client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        try {
            return future.orTimeout(requestTimeout.toMillis(), TimeUnit.MILLISECONDS).get();
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new FetchException("download interrupted", e, false);
        } catch (ExecutionException e) {
            future.cancel(true);
            Throwable cause = e.getCause();
            if (cause instanceof TimeoutException) {
                throw new FetchException(
                        "no response within " + requestTimeout.toMillis() + " ms", cause, true);
            }
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new FetchException("download failed", cause, true);
        }
    }

    private static void moveAtomic(Path source, Path target) throws IOException {
        try {
            Files.move(source, target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String readLimited(InputStream in, int limit) {
        try (in) {
            byte[] data = in.readNBytes(limit);
            return new String(data, StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static void sleep(Duration duration) throws IOException {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException("download interrupted", e, false);
        }
    }

    /**
     * Wraps the response stream and aborts it when no bytes arrive within the
     * idle timeout. Closing the streaming body unblocks the pending read.
     */
    private static final class IdleTimeoutInputStream extends FilterInputStream {

        private final ScheduledExecutorService scheduler;
        private final long timeoutMillis;
        private volatile ScheduledFuture<?> timer;
        private volatile boolean timedOut;

        IdleTimeoutInputStream(
                InputStream in, ScheduledExecutorService scheduler, long timeoutMillis) {
            super(in);
            this.scheduler = scheduler;
            this.timeoutMillis = Math.max(1, timeoutMillis);
        }

        @Override
        public int read() throws IOException {
            return readWithWatchdog(in::read);
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            return readWithWatchdog(() -> in.read(buffer, offset, length));
        }

        private int readWithWatchdog(ReadOperation operation) throws IOException {
            timedOut = false;
            timer = scheduler.schedule(this::abort, timeoutMillis, TimeUnit.MILLISECONDS);
            try {
                int result = operation.read();
                if (timedOut) {
                    throw stalledError(null);
                }
                return result;
            } catch (IOException e) {
                if (timedOut && !(e instanceof FetchException)) {
                    throw stalledError(e);
                }
                throw e;
            } finally {
                ScheduledFuture<?> pending = timer;
                timer = null;
                if (pending != null) {
                    pending.cancel(false);
                }
            }
        }

        private FetchException stalledError(Throwable cause) {
            String message = "download stalled for more than " + timeoutMillis + " ms";
            return cause == null
                    ? new FetchException(message, true)
                    : new FetchException(message, cause, true);
        }

        private void abort() {
            timedOut = true;
            try {
                in.close();
            } catch (IOException ignored) {
                // The pending read reports the stall.
            }
        }

        @FunctionalInterface
        private interface ReadOperation {
            int read() throws IOException;
        }
    }
}
