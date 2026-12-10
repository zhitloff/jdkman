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

class MicrosoftJdkCatalogTest {

    private static final String RESOURCE =
            "/files/microsoft-jdk-21.0.13.1-macos-aarch64.tar.gz";

    private HttpServer server;
    private volatile String baseUrl;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void resolvesAliasAndMapsVersion() throws Exception {
        MicrosoftJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "microsoft", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(
                    "microsoft:21:macos:aarch64:tar.gz:21.0.13.1");
            assertThat(item.distribution()).isEqualTo("microsoft");
            assertThat(item.javaVersion()).isEqualTo("21.0.13.1");
            assertThat(item.termOfSupport()).isEqualTo("lts");
            assertThat(item.sizeOrZero()).isEqualTo(12345);
        });

        JdkDetail detail = catalog.detail(result.getFirst().id());
        assertThat(detail.directDownloadUri()).endsWith(RESOURCE);
        assertThat(detail.checksum()).isNull();
    }

    @Test
    void invalidAliasIsSkipped() throws Exception {
        MicrosoftJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "microsoft", "8", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
    }

    @Test
    void blankSearchKeepsOnlySupportedMajors() throws Exception {
        MicrosoftJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "microsoft", "", false, "aarch64", "macos", "tar.gz", null, false)))
                .extracting(JdkPackage::javaVersion)
                .containsExactly("21.0.13.1");
    }

    private MicrosoftJdkCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/download-jdk/", exchange -> {
            try {
                String path = exchange.getRequestURI().getPath();
                if (path.contains("microsoft-jdk-21-")) {
                    redirect(exchange, baseUrl + RESOURCE);
                } else {
                    redirect(exchange, baseUrl + "/bing");
                }
            } finally {
                exchange.close();
            }
        });
        server.createContext("/files/", exchange -> {
            try {
                exchange.getResponseHeaders().add("Content-Length", "12345");
                exchange.sendResponseHeaders(200, -1);
            } finally {
                exchange.close();
            }
        });
        server.createContext("/bing", exchange -> {
            try {
                exchange.getResponseHeaders().add("Content-Length", "0");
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
        return new MicrosoftJdkCatalog(http, baseUrl);
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }
}
