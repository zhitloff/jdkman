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
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.fetch.HttpFetcher;

class AdoptiumJdkCatalogTest {

    private static final String RELEASE_21 = """
            [
              {
                "release_name":"jdk-21.0.13.1+2",
                "release_type":"ga",
                "version_data":{
                  "build":2,"major":21,"security":13,
                  "openjdk_version":"21.0.13.1+2-LTS",
                  "optional":"LTS",
                  "semver":"21.0.13+100000002.0.LTS"
                },
                "binaries":[
                  {
                    "architecture":"aarch64","os":"mac","image_type":"jdk","jvm_impl":"hotspot",
                    "package":{
                      "name":"OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.13.1_2.tar.gz",
                      "link":"https://example.test/jdk21.tar.gz",
                      "checksum":"48067f2b7c958ed104a9d8a5749be7d25220b0a356b4d2d1bcfaab3e16ad0b14",
                      "checksum_link":"https://example.test/jdk21.tar.gz.sha256.txt",
                      "metadata_link":"https://example.test/jdk21.tar.gz.json",
                      "signature_link":"https://example.test/jdk21.tar.gz.sig",
                      "size":199772678
                    }
                  },
                  {
                    "architecture":"aarch64","os":"mac","image_type":"jdk","jvm_impl":"hotspot",
                    "installer":{
                      "name":"OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.13.1_2.pkg",
                      "link":"https://example.test/jdk21.pkg",
                      "checksum":"efaa8da42730b7128a0876bfffa9402e329ad54c66395a2ab34daacedb069321",
                      "size":200287379
                    }
                  }
                ]
              }
            ]
            """;

    private static final String RELEASE_8 = """
            [
              {
                "release_name":"jdk8u514-b01",
                "release_type":"ga",
                "version_data":{
                  "build":1,"major":8,"security":514,
                  "openjdk_version":"1.8.0_514-b01",
                  "semver":"8.0.514+1"
                },
                "binaries":[
                  {
                    "architecture":"aarch64","os":"mac","image_type":"jdk","jvm_impl":"hotspot",
                    "package":{
                      "name":"OpenJDK8U-jdk_aarch64_mac_hotspot_8u514b01.tar.gz",
                      "link":"https://example.test/jdk8.tar.gz",
                      "checksum":"1111111111111111111111111111111111111111111111111111111111111111",
                      "checksum_link":"https://example.test/jdk8.tar.gz.sha256.txt",
                      "size":100
                    }
                  }
                ]
              }
            ]
            """;

    private static final String RELEASE_28_EA = """
            [
              {
                "release_name":"jdk-28+27-ea-beta",
                "release_type":"ea",
                "version_data":{
                  "build":27,"major":28,"security":0,
                  "openjdk_version":"28-beta+27-ea",
                  "optional":"ea",
                  "semver":"28.0.0-beta+27.0.ea"
                },
                "binaries":[
                  {
                    "architecture":"aarch64","os":"mac","image_type":"jdk","jvm_impl":"hotspot",
                    "package":{
                      "name":"OpenJDK28U-jdk_aarch64_mac_hotspot_28_27-ea.tar.gz",
                      "link":"https://example.test/jdk28ea.tar.gz",
                      "checksum":"2222222222222222222222222222222222222222222222222222222222222222",
                      "size":200
                    }
                  }
                ]
              }
            ]
            """;

    private static final String RELEASE_27 = """
            [
              {
                "release_name":"jdk-27.0.1.1+4",
                "release_type":"ga",
                "version_data":{
                  "build":4,"major":27,"security":1,
                  "openjdk_version":"27.0.1.1+4-LTS",
                  "optional":"LTS",
                  "semver":"27.0.1+100000004.1.LTS"
                },
                "binaries":[
                  {
                    "architecture":"aarch64","os":"mac","image_type":"jdk","jvm_impl":"hotspot",
                    "package":{
                      "name":"OpenJDK27U-jdk_aarch64_mac_hotspot_27.0.1.1_4.tar.gz",
                      "link":"https://example.test/jdk27.tar.gz",
                      "checksum":"3333333333333333333333333333333333333333333333333333333333333333",
                      "checksum_link":"https://example.test/jdk27.tar.gz.sha256.txt",
                      "size":300
                    }
                  }
                ]
              }
            ]
            """;

    private HttpServer server;
    private volatile String lastQuery;
    private volatile String lastRawPath;
    private final AtomicInteger requests = new AtomicInteger();
    private List<Integer> availableReleases = List.of(21, 8);
    private int slowFeature;
    private Duration slowFeatureDelay = Duration.ZERO;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void slowFeatureIsFetchedAfterTheFastWindow() throws Exception {
        availableReleases = List.of(27, 21);
        slowFeature = 27;
        slowFeatureDelay = Duration.ofMillis(400);
        AdoptiumJdkCatalog catalog = catalog(Duration.ofMillis(100));

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "temurin", "", false, "aarch64", "macos", "tar.gz", null, true));

        assertThat(result).extracting(JdkPackage::javaVersion)
                .containsExactlyInAnyOrder("27.0.1.1+4", "21.0.13.1+2");
    }

    @Test
    void searchMajorUsesLatestFeatureRelease() throws Exception {
        AdoptiumJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "temurin", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).hasSize(1);
        JdkPackage item = result.getFirst();
        assertThat(item.distribution()).isEqualTo("temurin");
        assertThat(item.javaVersion()).isEqualTo("21.0.13.1+2");
        assertThat(item.releaseStatus()).isEqualTo("ga");
        assertThat(item.termOfSupport()).isEqualTo("lts");
        assertThat(item.filename()).isEqualTo("OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.13.1_2.tar.gz");
        assertThat(item.sizeOrZero()).isEqualTo(199772678);
        assertThat(lastRawPath).isEqualTo("/v3/assets/feature_releases/21/ga");
        Map<String, String> query = query(lastQuery);
        assertThat(query)
                .containsEntry("os", "mac")
                .containsEntry("architecture", "aarch64")
                .containsEntry("image_type", "jdk")
                .containsEntry("heap_size", "normal")
                .containsEntry("vendor", "eclipse")
                .containsEntry("page", "0")
                .containsEntry("page_size", "1")
                .containsEntry("sort_order", "DESC");
    }

    @Test
    void blankSearchUsesAvailableReleases() throws Exception {
        AdoptiumJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "temurin", "", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).extracting(JdkPackage::javaVersion)
                .containsExactlyInAnyOrder("21.0.13.1+2", "8.0.514+1");
        assertThat(result).filteredOn(item -> item.major() == 8)
                .singleElement()
                .satisfies(item -> assertThat(item.javaVersion()).isEqualTo("8.0.514+1"));
    }

    @Test
    void detailUsesReleaseNameEndpoint() throws Exception {
        AdoptiumJdkCatalog catalog = catalog();

        JdkDetail detail = catalog.detail("adoptium:jdk-21.0.13.1+2:mac:aarch64:tar.gz");

        assertThat(lastRawPath)
                .isEqualTo("/v3/assets/release_name/eclipse/jdk-21.0.13.1%2B2");
        assertThat(query(lastQuery))
                .containsEntry("os", "mac")
                .containsEntry("architecture", "aarch64")
                .containsEntry("image_type", "jdk");
        assertThat(detail.directDownloadUri()).isEqualTo("https://example.test/jdk21.tar.gz");
        assertThat(detail.checksumType()).isEqualTo("sha256");
        assertThat(detail.checksumUri()).isEqualTo("https://example.test/jdk21.tar.gz.sha256.txt");
    }

    @Test
    void unsupportedDistributionReturnsEmptyWithoutRequests() throws Exception {
        AdoptiumJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "corretto", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).isEmpty();
        assertThat(requests).hasValue(0);
    }

    @Test
    void distributionsListsTemurin() throws Exception {
        List<Distribution> distributions = catalog().distributions();

        assertThat(distributions).singleElement().satisfies(distribution -> {
            assertThat(distribution.name()).isEqualTo("Temurin");
            assertThat(distribution.apiParameter()).isEqualTo("temurin");
            assertThat(distribution.availableEnabled()).isTrue();
        });
    }

    @Test
    void earlyAccessFallsBackToEaEndpoint() throws Exception {
        AdoptiumJdkCatalog catalog = catalog();

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "temurin", "28", true, "aarch64", "macos", "tar.gz", null, false));

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.javaVersion()).isEqualTo("28-beta+27-ea");
            assertThat(item.releaseStatus()).isEqualTo("ea");
        });
    }

    private AdoptiumJdkCatalog catalog() throws IOException {
        return catalog(Duration.ofSeconds(6));
    }

    private AdoptiumJdkCatalog catalog(Duration initialLoadTimeout) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/v3/info/available_releases", exchange -> {
            try {
                requests.incrementAndGet();
                respond(exchange, "{\"available_releases\":" + availableReleases
                        + ",\"most_recent_feature_version\":28}");
            } finally {
                exchange.close();
            }
        });
        server.createContext("/v3/assets/feature_releases/", exchange -> {
            try {
                requests.incrementAndGet();
                lastRawPath = exchange.getRequestURI().getRawPath();
                lastQuery = exchange.getRequestURI().getRawQuery();
                String path = exchange.getRequestURI().getPath();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                if (path.endsWith("/" + slowFeature + "/ga")) {
                    sleep(slowFeatureDelay);
                }
                if (path.endsWith("/21/ga")) {
                    respond(exchange, RELEASE_21);
                } else if (path.endsWith("/8/ga")) {
                    respond(exchange, RELEASE_8);
                } else if (path.endsWith("/27/ga")) {
                    respond(exchange, RELEASE_27);
                } else if (path.endsWith("/28/ea")) {
                    respond(exchange, RELEASE_28_EA);
                } else {
                    respond(exchange, 404, "");
                }
            } finally {
                exchange.close();
            }
        });
        server.createContext("/v3/assets/release_name/eclipse/", exchange -> {
            try {
                requests.incrementAndGet();
                lastRawPath = exchange.getRequestURI().getRawPath();
                lastQuery = exchange.getRequestURI().getRawQuery();
                respond(exchange, RELEASE_21.substring(1, RELEASE_21.length() - 2));
            } finally {
                exchange.close();
            }
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        HttpFetcher http = new HttpFetcher(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                1,
                Duration.ofMillis(5));
        return new AdoptiumJdkCatalog(
                http, baseUrl, initialLoadTimeout);
    }

    private static void sleep(Duration delay) {
        if (delay == null || delay.isZero() || delay.isNegative()) {
            return;
        }
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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
