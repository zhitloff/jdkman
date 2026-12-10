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
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class HttpFetcherTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void fetchesAndDecodesJson() throws Exception {
        URI uri = serve(exchange -> {
            byte[] body = "{\"result\":[{\"name\":\"x\"}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });

        Response response = fetcher().getJson(uri, Response.class, 1024);

        assertThat(response.result()).hasSize(1);
        assertThat(response.result().getFirst().name()).isEqualTo("x");
    }

    @Test
    void retriesServerErrors() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        URI uri = serve(exchange -> {
            int attempt = attempts.incrementAndGet();
            byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(attempt == 1 ? 500 : 200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });

        assertThat(fetcher().getString(uri, "text/plain", 1024)).isEqualTo("ok");
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void doesNotRetryNotFound() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        URI uri = serve(exchange -> {
            attempts.incrementAndGet();
            exchange.sendResponseHeaders(404, 0);
            exchange.close();
        });

        assertThatThrownBy(() -> fetcher().getString(uri, "text/plain", 1024))
                .isInstanceOfSatisfying(FetchException.class, e -> assertThat(e.retryable()).isFalse());
        assertThat(attempts.get()).isEqualTo(1);
    }

    @Test
    void enforcesResponseLimit() throws Exception {
        URI uri = serve(exchange -> {
            byte[] body = new byte[100];
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });

        assertThatThrownBy(() -> fetcher().getBytes(uri, "application/json", 10))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("exceeds");
    }

    @Test
    void wrapsInvalidJson() throws Exception {
        URI uri = serve(exchange -> {
            byte[] body = "not json".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });

        assertThatThrownBy(() -> fetcher().getJson(uri, Response.class, 1024))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("decode JSON");
    }

    private HttpFetcher fetcher() {
        return new HttpFetcher(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                3,
                Duration.ofMillis(5));
    }

    private URI serve(com.sun.net.httpserver.HttpHandler handler) throws IOException {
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

    private record Response(java.util.List<Item> result) {
    }

    private record Item(String name) {
    }
}
