package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.HttpFetcher;

class ZuluJdkCatalogTest {

    private static final String PACKAGES = """
            [
              {
                "package_uuid":"uuid-21",
                "name":"zulu21.54.201-ca-jdk21.0.13.1-macosx_aarch64.tar.gz",
                "download_url":"https://example.test/zulu21.tar.gz",
                "java_version":[21,0,13,1],
                "latest":true,
                "product":"zulu",
                "java_package_type":"jdk",
                "release_status":"ga",
                "javafx_bundled":false,
                "crac_supported":false
              },
              {
                "package_uuid":"uuid-fx",
                "name":"zulu21.54.201-ca-fx-jdk21.0.13.1-macosx_aarch64.tar.gz",
                "download_url":"https://example.test/zulu21fx.tar.gz",
                "java_version":[21,0,13,1],
                "latest":true,
                "product":"zulu",
                "java_package_type":"jdk",
                "release_status":"ga",
                "javafx_bundled":true,
                "crac_supported":false
              },
              {
                "package_uuid":"uuid-crac",
                "name":"zulu21.54.203-ca-crac-jdk21.0.13.1.1-macosx_aarch64.tar.gz",
                "download_url":"https://example.test/zulu21crac.tar.gz",
                "java_version":[21,0,13,1,1],
                "latest":true,
                "product":"zulu",
                "java_package_type":"jdk",
                "release_status":"ga",
                "javafx_bundled":false,
                "crac_supported":true
              }
            ]
            """;

    private static final String EA_PACKAGE = """
            [
              {
                "package_uuid":"uuid-ea",
                "name":"zulu28.30.201-ca-jdk28.0.1-macosx_aarch64.tar.gz",
                "download_url":"https://example.test/zulu28.tar.gz",
                "java_version":[28,0,1],
                "latest":true,
                "product":"zulu",
                "java_package_type":"jdk",
                "release_status":"ea",
                "javafx_bundled":false,
                "crac_supported":false
              }
            ]
            """;

    private static final String DETAIL = """
            {
              "package_uuid":"uuid-21",
              "name":"zulu21.54.201-ca-jdk21.0.13.1-macosx_aarch64.tar.gz",
              "download_url":"https://example.test/zulu21.tar.gz",
              "java_version":[21,0,13,1],
              "sha256_hash":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
              "size":123456,
              "support_term":"lts"
            }
            """;

    private HttpServer server;
    private volatile String lastQuery;
    private volatile String lastPath;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile boolean eaResponse;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void searchMapsZuluPackageAndFiltersBundles() throws Exception {
        ZuluJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "zulu", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo("zulu:uuid-21");
            assertThat(item.distribution()).isEqualTo("zulu");
            assertThat(item.javaVersion()).isEqualTo("21.0.13.1");
            assertThat(item.major()).isEqualTo(21);
            assertThat(item.termOfSupport()).isEqualTo("lts");
            assertThat(item.filename())
                    .isEqualTo("zulu21.54.201-ca-jdk21.0.13.1-macosx_aarch64.tar.gz");
        });
        Map<String, String> query = query(lastQuery);
        assertThat(query)
                .containsEntry("os", "macos")
                .containsEntry("arch", "aarch64")
                .containsEntry("archive_type", "tar.gz")
                .containsEntry("java_package_type", "jdk")
                .containsEntry("javafx_bundled", "false")
                .containsEntry("crac_supported", "false")
                .containsEntry("release_status", "ga")
                .containsEntry("latest", "true")
                .containsEntry("java_version", "21");
        assertThat(query).doesNotContainKey("lib_c_type");
    }

    @Test
    void linuxRequestsGlibc() throws Exception {
        ZuluJdkCatalog catalog = catalog();

        catalog.search(new SearchOptions(
                "zulu", "", false, "x64", "linux", "tar.gz", null, false));

        assertThat(query(lastQuery)).containsEntry("lib_c_type", "glibc");
    }

    @Test
    void earlyAccessQueriesEaStatus() throws Exception {
        eaResponse = true;
        ZuluJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "zulu", "28", true, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.javaVersion()).isEqualTo("28.0.1");
            assertThat(item.releaseStatus()).isEqualTo("ea");
        });
        assertThat(query(lastQuery)).containsEntry("release_status", "ea");
    }

    @Test
    void detailUsesPackageUuidAndReturnsSha256() throws Exception {
        ZuluJdkCatalog catalog = catalog();

        JdkDetail detail = catalog.detail("zulu:uuid-21");

        assertThat(lastPath).isEqualTo("/metadata/v1/zulu/packages/uuid-21");
        assertThat(detail.directDownloadUri()).isEqualTo("https://example.test/zulu21.tar.gz");
        assertThat(detail.checksumType()).isEqualTo("sha256");
        assertThat(detail.checksum()).isEqualTo(
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
    }

    @Test
    void unsupportedDistributionReturnsEmpty() throws Exception {
        ZuluJdkCatalog catalog = catalog();

        assertThat(catalog.search(new SearchOptions(
                "corretto", "21", false, "aarch64", "macos", "tar.gz", null, false)))
                .isEmpty();
        assertThat(requests).hasValue(0);
    }

    private ZuluJdkCatalog catalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/metadata/v1/zulu/packages/", exchange -> {
            try {
                requests.incrementAndGet();
                lastPath = exchange.getRequestURI().getPath();
                lastQuery = exchange.getRequestURI().getRawQuery();
                if ("/metadata/v1/zulu/packages/".equals(lastPath)) {
                    boolean ea = query(lastQuery).getOrDefault("release_status", "").equals("ea");
                    respond(exchange, ea && eaResponse ? EA_PACKAGE : PACKAGES);
                } else if (lastPath.startsWith("/metadata/v1/zulu/packages/")) {
                    respond(exchange, DETAIL);
                } else {
                    respond(exchange, 404, "");
                }
            } finally {
                exchange.close();
            }
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/metadata/v1";
        HttpFetcher http = new HttpFetcher(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                1,
                Duration.ofMillis(5));
        return new ZuluJdkCatalog(
                http,
                new CatalogProperties(null, null, null, null, null),
                baseUrl);
    }

    private static Map<String, String> query(String rawQuery) {
        Map<String, String> values = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return values;
        }
        for (String pair : rawQuery.split("&")) {
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            values.put(
                    URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return values;
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        respond(exchange, 200, body);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, data.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(data);
        }
    }
}
