package dev.jdkman.fetch;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Small GET/HEAD client for catalog endpoints. It retries 429/5xx and network
 * failures, limits the response size and decodes JSON with Jackson 3.
 */
public final class HttpFetcher {

    private final HttpClient client;
    private final JsonMapper mapper;
    private final String userAgent;
    private final Duration requestTimeout;
    private final int maxAttempts;
    private final Duration retryDelay;
    private final Map<String, String> headers;

    public HttpFetcher(HttpClient client, JsonMapper mapper, String userAgent, Duration requestTimeout) {
        this(client, mapper, userAgent, requestTimeout, 3, Duration.ofMillis(500));
    }

    public HttpFetcher(
            HttpClient client,
            JsonMapper mapper,
            String userAgent,
            Duration requestTimeout,
            int maxAttempts,
            Duration retryDelay) {
        this(client, mapper, userAgent, requestTimeout, maxAttempts, retryDelay, Map.of());
    }

    public HttpFetcher(
            HttpClient client,
            JsonMapper mapper,
            String userAgent,
            Duration requestTimeout,
            int maxAttempts,
            Duration retryDelay,
            Map<String, String> headers) {
        this.client = Objects.requireNonNull(client, "client");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.userAgent = userAgent == null || userAgent.isBlank() ? "jdkman/dev" : userAgent;
        this.requestTimeout = requestTimeout == null ? Duration.ofSeconds(60) : requestTimeout;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryDelay = retryDelay == null ? Duration.ofMillis(500) : retryDelay;
        this.headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    public byte[] getBytes(URI uri, String accept, int maxBytes) throws IOException {
        Objects.requireNonNull(uri, "uri");
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        String acceptHeader = accept == null || accept.isBlank() ? "*/*" : accept;

        IOException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest request = request(uri, acceptHeader).GET().build();

                HttpResponse<byte[]> response;
                try {
                    response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("request interrupted", e, false);
                }

                int status = response.statusCode();
                byte[] body = response.body() == null ? new byte[0] : response.body();
                if (status != 200) {
                    String detail = new String(body, 0, Math.min(body.length, 1024), StandardCharsets.UTF_8)
                            .trim();
                    boolean retryable = status == 429 || status >= 500;
                    throw new FetchException(
                            "HTTP " + status + (detail.isBlank() ? "" : ": " + detail), retryable);
                }
                if (body.length > maxBytes) {
                    throw new FetchException("response exceeds " + maxBytes + " bytes", false);
                }
                return body;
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
        throw last == null ? new FetchException("request failed", false) : last;
    }

    /** Performs a HEAD request and returns the final URI after redirects. */
    public HeadResult head(URI uri) throws IOException {
        Objects.requireNonNull(uri, "uri");

        IOException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest request = request(uri, null)
                        .method("HEAD", HttpRequest.BodyPublishers.noBody())
                        .build();

                HttpResponse<Void> response;
                try {
                    response = client.send(request, HttpResponse.BodyHandlers.discarding());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("request interrupted", e, false);
                }

                int status = response.statusCode();
                if (status != 200) {
                    boolean retryable = status == 429 || status >= 500;
                    throw new FetchException("HTTP " + status, retryable);
                }
                long length = response.headers()
                        .firstValueAsLong("content-length")
                        .orElse(0L);
                return new HeadResult(response.uri(), length);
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
        throw last == null ? new FetchException("request failed", false) : last;
    }

    public String getString(URI uri, String accept, int maxBytes) throws IOException {
        return new String(getBytes(uri, accept, maxBytes), StandardCharsets.UTF_8);
    }

    public <T> T getJson(URI uri, Class<T> type, int maxBytes) throws IOException {
        byte[] data = getBytes(uri, "application/json", maxBytes);
        try {
            return mapper.readValue(data, type);
        } catch (RuntimeException e) {
            throw new FetchException("cannot decode JSON from " + uri, e, false);
        }
    }

    public <T> T getJson(URI uri, TypeReference<T> type, int maxBytes) throws IOException {
        byte[] data = getBytes(uri, "application/json", maxBytes);
        try {
            return mapper.readValue(data, type);
        } catch (RuntimeException e) {
            throw new FetchException("cannot decode JSON from " + uri, e, false);
        }
    }

    private HttpRequest.Builder request(URI uri, String accept) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(requestTimeout);
        builder.header("User-Agent", userAgent);
        if (accept != null && !accept.isBlank()) {
            builder.header("Accept", accept);
        }
        headers.forEach(builder::header);
        return builder;
    }

    private static void sleep(Duration duration) throws IOException {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException("request interrupted", e, false);
        }
    }

    public record HeadResult(URI uri, long contentLength) {
    }
}
