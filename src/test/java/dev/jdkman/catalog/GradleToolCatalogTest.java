package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.HttpFetcher;

class GradleToolCatalogTest {

    private static final String VERSIONS = """
            [
              {"version":"9.2.1","final":true,"downloadUrl":"https://example.test/gradle-9.2.1-bin.zip","checksumUrl":"https://example.test/gradle-9.2.1-bin.zip.sha256","checksum":"abc","buildTime":"20251117134048+0000"},
              {"version":"10.0.0-rc-1","final":false,"rcFor":"10.0.0"},
              {"version":"9.3-20260101000000+0000","snapshot":true},
              {"version":"9.2.2","final":true,"broken":true}
            ]
            """;

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void parsesFiltersAndSortsCatalog() throws Exception {
        GradleToolCatalog catalog = catalog();

        List<ToolVersion> versions = catalog.catalog();

        assertThat(versions).extracting(ToolVersion::version)
                .containsExactly("10.0.0-rc-1", "9.2.1");
        Map<String, ToolVersion> byVersion = versions.stream()
                .collect(Collectors.toMap(ToolVersion::version, item -> item));

        ToolVersion stable = byVersion.get("9.2.1");
        assertThat(stable.channel()).isEqualTo("stable");
        assertThat(stable.downloadUrl()).isEqualTo("https://example.test/gradle-9.2.1-bin.zip");
        assertThat(stable.checksumUrl()).endsWith(".sha256");
        assertThat(stable.checksum()).isEqualTo("abc");
        assertThat(stable.checksumType()).isEqualTo("sha256");
        assertThat(stable.filename()).isEqualTo("gradle-9.2.1-bin.zip");

        ToolVersion rc = byVersion.get("10.0.0-rc-1");
        assertThat(rc.channel()).isEqualTo("pre-release");
        assertThat(rc.downloadUrl()).isEqualTo(serverUrl() + "/distributions/gradle-10.0.0-rc-1-bin.zip");
        assertThat(rc.filename()).isEqualTo("gradle-10.0.0-rc-1-bin.zip");
    }

    @Test
    void cachesCatalogForTenMinutes() throws Exception {
        GradleToolCatalog catalog = catalog();

        catalog.catalog();
        catalog.catalog();

        assertThat(calls.get()).isEqualTo(1);
    }

    private GradleToolCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/versions/all", exchange -> {
            try {
                calls.incrementAndGet();
                byte[] data = VERSIONS.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(data);
                }
            } finally {
                exchange.close();
            }
        });
        server.start();

        HttpFetcher http = new HttpFetcher(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                3,
                Duration.ofMillis(5));
        return new GradleToolCatalog(
                http,
                new CatalogProperties("http://unused", "http://unused", serverUrl(), null, null),
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                Duration.ofMinutes(10));
    }

    private String serverUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
