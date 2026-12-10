package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.fetch.HttpFetcher;

class GithubReleaseJdkCatalogTest {

    private static final String RELEASES = """
            [
              {
                "tag_name":"sapmachine-27.0.1.1",
                "name":"SAP Machine 27.0.1.1",
                "draft":false,
                "prerelease":false,
                "assets":[
                  {
                    "name":"sapmachine-jdk-27.0.1.1_linux-x64_bin.tar.gz",
                    "browser_download_url":"https://example.test/linux.tar.gz",
                    "size":100,
                    "digest":"sha256:1111111111111111111111111111111111111111111111111111111111111111"
                  },
                  {
                    "name":"sapmachine-jdk-27.0.1.1_macos-aarch64_bin.tar.gz",
                    "browser_download_url":"https://example.test/mac.tar.gz",
                    "size":200,
                    "digest":"sha256:2222222222222222222222222222222222222222222222222222222222222222"
                  },
                  {
                    "name":"sapmachine-jdk-27.0.1.1_windows-x64_bin.zip",
                    "browser_download_url":"https://example.test/windows.zip",
                    "size":300,
                    "digest":"sha256:3333333333333333333333333333333333333333333333333333333333333333"
                  },
                  {
                    "name":"sapmachine-jdk-27.0.1.1_macos-aarch64_bin-symbols.tar.gz",
                    "browser_download_url":"https://example.test/symbols.tar.gz",
                    "size":400,
                    "digest":"sha256:4444444444444444444444444444444444444444444444444444444444444444"
                  }
                ]
              }
            ]
            """;

    private HttpServer server;
    private volatile String lastPath;
    private volatile String lastQuery;
    private final AtomicInteger requests = new AtomicInteger();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void searchPicksPlatformAssetAndUsesDigest() throws Exception {
        GithubReleaseJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "sap_machine", "27", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.distribution()).isEqualTo("sap_machine");
            assertThat(item.javaVersion()).isEqualTo("27.0.1.1");
            assertThat(item.major()).isEqualTo(27);
            assertThat(item.termOfSupport()).isNull();
            assertThat(item.filename())
                    .isEqualTo("sapmachine-jdk-27.0.1.1_macos-aarch64_bin.tar.gz");
            assertThat(item.sizeOrZero()).isEqualTo(200);
        });
        assertThat(lastPath).isEqualTo("/repos/SAP/SapMachine/releases");
        assertThat(lastQuery).contains("per_page=100").contains("page=0");

        JdkDetail detail = catalog.detail(result.getFirst().id());
        assertThat(detail.directDownloadUri()).isEqualTo("https://example.test/mac.tar.gz");
        assertThat(detail.checksumType()).isEqualTo("sha256");
        assertThat(detail.checksum()).isEqualTo(
                "2222222222222222222222222222222222222222222222222222222222222222");
    }

    @Test
    void invalidateForcesFreshReleaseLookup() throws Exception {
        GithubReleaseJdkCatalog catalog = catalog();
        SearchOptions options = new SearchOptions(
                "sap_machine", "27", false, "aarch64", "macos", "tar.gz", null, false);

        catalog.search(options);
        catalog.search(options);
        assertThat(requests).hasValue(1);

        catalog.invalidate();
        catalog.search(options);
        assertThat(requests).hasValue(2);
    }

    @Test
    void filtersVersionAndVendor() throws Exception {
        GithubReleaseJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "sap_machine", "21", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
        assertThat(catalog.search(new SearchOptions(
                "graalvm", "27", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
    }

    @Test
    void vendorVersionExtractorsHandleLegacyTags() {
        assertThat(GithubJdkVendors.dragonwellVersion(
                "dragonwell-standard-8.31.30_jdk8u514-ga"))
                .isEqualTo("8.0.514");
        assertThat(GithubJdkVendors.dragonwellVersion(
                "dragonwell-extended-21.0.13.1.14+2_jdk-21.0.13.1-ga"))
                .isEqualTo("21.0.13.1");
        assertThat(GithubJdkVendors.konaVersion("8.0.29-GA")).isEqualTo("8.0.29");
        assertThat(GithubJdkVendors.konaVersion("kona11.0.33.1")).isEqualTo("11.0.33.1");
        assertThat(GithubJdkVendors.firstVersion("graal-25.6.5.1")).isEqualTo("25.6.5.1");
    }

    private GithubReleaseJdkCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/repos/SAP/SapMachine/releases", exchange -> {
            try {
                requests.incrementAndGet();
                lastPath = exchange.getRequestURI().getPath();
                lastQuery = exchange.getRequestURI().getRawQuery();
                respond(exchange, RELEASES);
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
                1,
                Duration.ofMillis(5));
        return new GithubReleaseJdkCatalog(
                http,
                "http://127.0.0.1:" + server.getAddress().getPort(),
                GithubJdkVendors.sapMachine());
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, data.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(data);
        }
    }
}
