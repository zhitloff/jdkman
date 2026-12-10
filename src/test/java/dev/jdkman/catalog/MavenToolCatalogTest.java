package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.HttpFetcher;

class MavenToolCatalogTest {

    private static final String METADATA = """
            <?xml version="1.0"?>
            <metadata>
              <versioning>
                <versions>
                  <version>3.9.10</version>
                  <version>3.9.11</version>
                  <version>3.10.0</version>
                  <version>4.0.0-rc-7</version>
                </versions>
              </versioning>
            </metadata>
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
    void parsesAndSortsCatalog() throws Exception {
        MavenToolCatalog catalog = catalog();

        List<ToolVersion> versions = catalog.catalog();

        assertThat(versions).extracting(ToolVersion::version)
                .containsExactly("4.0.0-rc-7", "3.10.0", "3.9.11", "3.9.10");
        ToolVersion rc = versions.getFirst();
        assertThat(rc.channel()).isEqualTo("pre-release");
        ToolVersion stable = versions.get(2);
        assertThat(stable.channel()).isEqualTo("stable");
        assertThat(stable.downloadUrl())
                .isEqualTo(serverUrl() + "/org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip");
        assertThat(stable.checksumUrl()).endsWith(".sha512");
        assertThat(stable.checksumType()).isEqualTo("sha512");
        assertThat(stable.filename()).isEqualTo("apache-maven-3.9.11-bin.zip");
    }

    @Test
    void cachesCatalogForTenMinutes() throws Exception {
        MavenToolCatalog catalog = catalog();

        catalog.catalog();
        catalog.catalog();

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void detectsPreReleaseMarkers() {
        assertThat(MavenToolCatalog.channelForMaven("3.9.11")).isEqualTo("stable");
        assertThat(MavenToolCatalog.channelForMaven("4.0.0-rc-7")).isEqualTo("pre-release");
        assertThat(MavenToolCatalog.channelForMaven("4.0.0-beta-1")).isEqualTo("pre-release");
        assertThat(MavenToolCatalog.channelForMaven("4.0.0-SNAPSHOT")).isEqualTo("pre-release");
    }

    @Test
    void rejectsInvalidMetadata() {
        assertThatThrownBy(() -> MavenToolCatalog.parseVersions("<metadata>"))
                .isInstanceOf(IOException.class);
    }

    private MavenToolCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/org/apache/maven/apache-maven/maven-metadata.xml", exchange -> {
            try {
                calls.incrementAndGet();
                byte[] data = METADATA.getBytes(StandardCharsets.UTF_8);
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
        return new MavenToolCatalog(
                http,
                new CatalogProperties("http://unused", serverUrl(), "http://unused", null, null),
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                Duration.ofMinutes(10));
    }

    private String serverUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
