package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.fetch.HttpFetcher;

class CorrettoJdkCatalogTest {

    private static final String VERSION = "21.0.13.1.2";
    private static final String RESOURCE =
            "/downloads/resources/" + VERSION + "/amazon-corretto-" + VERSION
                    + "-macosx-aarch64.tar.gz";

    private HttpServer server;
    private volatile String baseUrl;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void resolvesLatestAliasAndChecksum() throws Exception {
        CorrettoJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "corretto", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(
                    "corretto:21:macos:aarch64:tar.gz:" + VERSION);
            assertThat(item.distribution()).isEqualTo("corretto");
            assertThat(item.javaVersion()).isEqualTo(VERSION);
            assertThat(item.major()).isEqualTo(21);
            assertThat(item.termOfSupport()).isEqualTo("lts");
            assertThat(item.sizeOrZero()).isEqualTo(12345);
            assertThat(item.filename()).isEqualTo(
                    "amazon-corretto-" + VERSION + "-macosx-aarch64.tar.gz");
        });

        JdkDetail detail = catalog.detail(result.getFirst().id());
        assertThat(detail.directDownloadUri()).endsWith(RESOURCE);
        assertThat(detail.checksumType()).isEqualTo("sha256");
        assertThat(detail.checksumUri()).isEqualTo(
                baseUrl + "/downloads/latest_sha256/amazon-corretto-21-aarch64-macos-jdk.tar.gz");
    }

    @Test
    void blankSearchKeepsOnlyAvailableMajors() throws Exception {
        CorrettoJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "corretto", "", false, "aarch64", "macos", "tar.gz", null, false)))
                .extracting(JdkPackage::javaVersion)
                .containsExactly(VERSION);
    }

    @Test
    void missingMajorReturnsEmpty() throws Exception {
        CorrettoJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "corretto", "22", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
    }

    @Test
    void unsupportedDistributionReturnsEmpty() throws Exception {
        CorrettoJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "zulu", "21", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
    }

    private CorrettoJdkCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/downloads/latest/", exchange -> {
            try {
                String path = exchange.getRequestURI().getPath();
                if (path.contains("amazon-corretto-21-")) {
                    redirect(exchange, baseUrl + RESOURCE);
                } else {
                    exchange.sendResponseHeaders(404, -1);
                }
            } finally {
                exchange.close();
            }
        });
        server.createContext("/downloads/resources/", exchange -> {
            try {
                exchange.getResponseHeaders().add("Content-Length", "12345");
                exchange.sendResponseHeaders(200, -1);
            } finally {
                exchange.close();
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        HttpFetcher http = new HttpFetcher(
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(5))
                        .build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                1,
                Duration.ofMillis(5));
        return new CorrettoJdkCatalog(http, baseUrl);
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }
}
