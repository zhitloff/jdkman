package dev.jdkman.fetch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloaderTest {

    @TempDir
    Path tmp;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void downloadsVerifiesAndReportsProgress() throws Exception {
        byte[] data = "hello jdk".getBytes(StandardCharsets.UTF_8);
        URI uri = serve(data, 200);
        String sha256 = Checksum.hash(data, "sha256");
        Path destination = tmp.resolve("out/jdk.tar.gz");
        List<ProgressEvent> events = new CopyOnWriteArrayList<>();

        DownloadResult result = downloader().download(
                uri,
                destination,
                new ChecksumSpec("sha256", sha256),
                data.length,
                new CancellationToken(),
                events::add);

        assertThat(Files.readAllBytes(destination)).isEqualTo(data);
        assertThat(result.algorithm()).isEqualTo("sha256");
        assertThat(result.checksum()).isEqualTo(sha256);
        assertThat(result.bytes()).isEqualTo(data.length);
        assertThat(destination.resolveSibling("jdk.tar.gz.part")).doesNotExist();
        assertThat(events)
                .extracting(ProgressEvent::phase)
                .contains("download", "verify", "done");
    }

    @Test
    void computesSha256WhenNoChecksumWasExpected() throws Exception {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        URI uri = serve(data, 200);
        Path destination = tmp.resolve("hello.txt");

        DownloadResult result = downloader().download(
                uri, destination, ChecksumSpec.none(), 0, null, null);

        assertThat(result.algorithm()).isEqualTo("sha256");
        assertThat(result.checksum()).isEqualTo(Checksum.hash(data, "sha256"));
    }

    @Test
    void checksumMismatchDeletesPartialFile() throws Exception {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        URI uri = serve(data, 200);
        Path destination = tmp.resolve("out/file.bin");
        String wrong = "0".repeat(64);

        assertThatThrownBy(() -> downloader().download(
                uri,
                destination,
                new ChecksumSpec("sha256", wrong),
                data.length,
                new CancellationToken(),
                ProgressListener.NOOP))
                .isInstanceOf(ChecksumMismatchException.class);

        assertThat(destination).doesNotExist();
        assertThat(destination.resolveSibling("file.bin.part")).doesNotExist();
    }

    @Test
    void sizeMismatchDeletesPartialFile() throws Exception {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);
        URI uri = serve(data, 200);
        Path destination = tmp.resolve("out/file.bin");

        assertThatThrownBy(() -> downloader().download(
                uri,
                destination,
                ChecksumSpec.none(),
                data.length + 1,
                new CancellationToken(),
                ProgressListener.NOOP))
                .isInstanceOf(SizeMismatchException.class);

        assertThat(destination).doesNotExist();
        assertThat(destination.resolveSibling("file.bin.part")).doesNotExist();
    }

    @Test
    void retriesRetryableServerErrors() throws Exception {
        byte[] data = "ok".getBytes(StandardCharsets.UTF_8);
        AtomicInteger attempts = new AtomicInteger();
        URI uri = serveDynamic(exchange -> {
            int attempt = attempts.incrementAndGet();
            byte[] body = attempt == 1 ? "boom".getBytes(StandardCharsets.UTF_8) : data;
            exchange.sendResponseHeaders(attempt == 1 ? 500 : 200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        Path destination = tmp.resolve("out/file.bin");

        downloader().download(uri, destination, ChecksumSpec.none(), data.length,
                new CancellationToken(), ProgressListener.NOOP);

        assertThat(attempts.get()).isEqualTo(2);
        assertThat(Files.readAllBytes(destination)).isEqualTo(data);
    }

    @Test
    void doesNotRetryNotFound() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        URI uri = serveDynamic(exchange -> {
            attempts.incrementAndGet();
            exchange.sendResponseHeaders(404, 0);
            exchange.close();
        });
        Path destination = tmp.resolve("out/file.bin");

        assertThatThrownBy(() -> downloader().download(
                uri, destination, ChecksumSpec.none(), 0,
                new CancellationToken(), ProgressListener.NOOP))
                .isInstanceOfSatisfying(FetchException.class, e -> assertThat(e.retryable()).isFalse());

        assertThat(attempts.get()).isEqualTo(1);
        assertThat(destination).doesNotExist();
    }

    @Test
    void cancellationDeletesPartialFile() throws Exception {
        byte[] data = new byte[1_000_000];
        URI uri = serveDynamic(exchange -> {
            try {
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    for (int offset = 0; offset < data.length; offset += 64 * 1024) {
                        out.write(data, offset, Math.min(64 * 1024, data.length - offset));
                        out.flush();
                        Thread.sleep(20);
                    }
                }
            } catch (Exception ignored) {
                // The client closes the connection after cancellation.
            } finally {
                exchange.close();
            }
        });
        Path destination = tmp.resolve("out/file.bin");
        CancellationToken token = new CancellationToken();

        assertThatThrownBy(() -> downloader().download(
                uri,
                destination,
                ChecksumSpec.none(),
                data.length,
                token,
                event -> {
                    if ("download".equals(event.phase())) {
                        token.cancel();
                    }
                }))
                .isInstanceOf(CancellationException.class);

        assertThat(destination).doesNotExist();
        assertThat(destination.resolveSibling("file.bin.part")).doesNotExist();
    }

    @Test
    void keepsDownloadingWhenTotalTimeExceedsRequestTimeout() throws Exception {
        byte[] data = "slow but steady".getBytes(StandardCharsets.UTF_8);
        URI uri = serveDynamic(exchange -> {
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                for (byte value : data) {
                    out.write(value);
                    out.flush();
                    pause(100);
                }
            }
        });
        Path destination = tmp.resolve("slow/file.bin");
        Downloader slow = new Downloader(
                client, "jdkman/test", Duration.ofSeconds(1), 1, Duration.ofMillis(5));

        slow.download(uri, destination, ChecksumSpec.none(), data.length,
                new CancellationToken(), ProgressListener.NOOP);

        assertThat(Files.readAllBytes(destination)).isEqualTo(data);
    }

    @Test
    void failsWhenTheBodyStallsLongerThanTheRequestTimeout() throws Exception {
        URI uri = serveDynamic(exchange -> {
            exchange.sendResponseHeaders(200, 1024);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(new byte[128]);
                out.flush();
                pause(2_000);
                out.write(new byte[896]);
            }
        });
        Path destination = tmp.resolve("stalled/file.bin");
        Downloader slow = new Downloader(
                client, "jdkman/test", Duration.ofMillis(500), 1, Duration.ofMillis(5));

        assertThatThrownBy(() -> slow.download(
                uri,
                destination,
                ChecksumSpec.none(),
                1024,
                new CancellationToken(),
                ProgressListener.NOOP))
                .isInstanceOfSatisfying(FetchException.class,
                        e -> assertThat(e.retryable()).isTrue());

        assertThat(destination).doesNotExist();
        assertThat(destination.resolveSibling("file.bin.part")).doesNotExist();
    }

    private Downloader downloader() {
        return new Downloader(
                client,
                "jdkman/test",
                Duration.ofSeconds(5),
                3,
                Duration.ofMillis(5));
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private URI serve(byte[] data, int status) throws IOException {
        return serveDynamic(exchange -> {
            exchange.sendResponseHeaders(status, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(data);
            }
        });
    }

    private URI serveDynamic(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/file", exchange -> {
            try {
                handler.handle(exchange);
            } catch (Exception ignored) {
                // Tests intentionally abort some transfers.
            } finally {
                exchange.close();
            }
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/file");
    }
}
