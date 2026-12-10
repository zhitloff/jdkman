package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.HttpFetcher;

class FoojayJdkCatalogTest {

    private static final String PACKAGES = """
            {"result":[
              {"id":"ga1","distribution":"temurin","major_version":21,"java_version":"21.0.13.1+2","release_status":"ga","term_of_support":"lts","package_type":"jdk","archive_type":"zip","operating_system":"windows","architecture":"x64","filename":"ga.zip","size":10,"links":{}},
              {"id":"ea1","distribution":"temurin","major_version":25,"java_version":"25-ea+36","release_status":"ea","term_of_support":"sts","package_type":"jdk","archive_type":"zip","operating_system":"windows","architecture":"x64","filename":"ea.zip","size":11,"links":{}},
              {"id":"int1","distribution":"temurin","major_version":26,"java_version":"26-internal+1","release_status":"internal","package_type":"jdk","archive_type":"zip","operating_system":"windows","architecture":"x64","filename":"int.zip","size":12,"links":{}}
            ]}
            """;

    private static final String DETAIL = """
            {"result":[{
              "filename":"OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip",
              "direct_download_uri":"https://example.test/jdk.zip",
              "checksum":"bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2",
              "checksum_type":"sha256",
              "checksum_uri":"https://example.test/jdk.zip.sha256.txt",
              "signature_uri":""
            }]}
            """;

    private static final String DISTRIBUTIONS = """
            {"result":[
              {"name":"Temurin","api_parameter":"temurin","vendor":"eclipse_foundation","maintained":true,"available":true},
              {"name":"Zulu","api_parameter":"zulu","vendor":"azul","maintained":true,"available":true}
            ]}
            """;

    private HttpServer server;
    private volatile String lastQuery;
    private volatile String lastPath;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void searchBuildsQueryAndFiltersUnsafeStatuses() throws Exception {
        FoojayJdkCatalog catalog = catalog();
        SearchOptions options = new SearchOptions(
                "temurin", "21.0.13.1", false, "x64", "windows", "zip", null, false);

        List<JdkPackage> result = catalog.search(options);

        assertThat(result).extracting(JdkPackage::id).containsExactly("ga1");
        Map<String, String> query = query(lastQuery);
        assertThat(query)
                .containsEntry("operating_system", "windows")
                .containsEntry("archive_type", "zip")
                .containsEntry("package_type", "jdk")
                .containsEntry("page_size", "1000")
                .containsEntry("architecture", "x64")
                .containsEntry("version", "21.0.13.1")
                .containsEntry("distro", "temurin")
                .containsEntry("release_status", "ga");
        assertThat(query).doesNotContainKey("latest");
    }

    @Test
    void majorVersionRequestsLatest() throws Exception {
        catalog().search(new SearchOptions(
                "temurin", "21", false, "x64", "windows", "zip", null, false));

        assertThat(query(lastQuery)).containsEntry("latest", "available");
    }

    @Test
    void missingVersionRequestsLatest() throws Exception {
        catalog().search(new SearchOptions(
                "temurin", "", false, "x64", "windows", "zip", null, false));

        assertThat(query(lastQuery)).containsEntry("latest", "available");
    }

    @Test
    void allBuildsOmitsLatest() throws Exception {
        catalog().search(new SearchOptions(
                "temurin", "21", false, "x64", "windows", "zip", null, true));

        assertThat(query(lastQuery)).doesNotContainKey("latest");
    }

    @Test
    void eaIncludesEaButNotInternal() throws Exception {
        List<JdkPackage> result = catalog().search(new SearchOptions(
                "temurin", "", true, "x64", "windows", "zip", null, false));

        assertThat(result).extracting(JdkPackage::id).containsExactly("ga1", "ea1");
        assertThat(query(lastQuery)).doesNotContainKey("release_status");
    }

    @Test
    void linuxFiltersLibc() throws Exception {
        String linuxPackages = """
                {"result":[
                  {"id":"musl","distribution":"temurin","major_version":21,"java_version":"21.0.13.1+2","release_status":"ga","package_type":"jdk","archive_type":"tar.gz","operating_system":"linux","lib_c_type":"musl","architecture":"x64","filename":"musl.tar.gz"},
                  {"id":"glibc","distribution":"temurin","major_version":21,"java_version":"21.0.13.1+2","release_status":"ga","package_type":"jdk","archive_type":"tar.gz","operating_system":"linux","lib_c_type":"glibc","architecture":"x64","filename":"glibc.tar.gz"}
                ]}
                """;
        FoojayJdkCatalog catalog = catalog(exchange -> respond(exchange, linuxPackages));

        List<JdkPackage> result = catalog.search(new SearchOptions(
                "temurin", "21", false, "x64", "linux", "tar.gz", null, false));

        assertThat(result).extracting(JdkPackage::id).containsExactly("glibc");
    }

    @Test
    void detailUsesIdsPath() throws Exception {
        FoojayJdkCatalog catalog = catalog();

        JdkDetail detail = catalog.detail("abc");

        assertThat(lastPath).isEqualTo("/disco/v3.0/ids/abc");
        assertThat(detail.directDownloadUri()).isEqualTo("https://example.test/jdk.zip");
        assertThat(detail.checksumType()).isEqualTo("sha256");
    }

    @Test
    void distributionsUsesExpectedPath() throws Exception {
        FoojayJdkCatalog catalog = catalog();

        List<Distribution> distributions = catalog.distributions();

        assertThat(lastPath).isEqualTo("/disco/v3.0/distributions");
        assertThat(distributions).extracting(Distribution::apiParameter)
                .containsExactly("temurin", "zulu");
    }

    private FoojayJdkCatalog catalog() throws IOException {
        return catalog(exchange -> {
            lastQuery = exchange.getRequestURI().getRawQuery();
            respond(exchange, PACKAGES);
        });
    }

    private FoojayJdkCatalog catalog(com.sun.net.httpserver.HttpHandler packagesHandler)
            throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/disco/v3.0/packages", exchange -> {
            try {
                packagesHandler.handle(exchange);
            } finally {
                exchange.close();
            }
        });
        server.createContext("/disco/v3.0/ids/", exchange -> {
            try {
                lastPath = exchange.getRequestURI().getPath();
                respond(exchange, DETAIL);
            } finally {
                exchange.close();
            }
        });
        server.createContext("/disco/v3.0/distributions", exchange -> {
            try {
                lastPath = exchange.getRequestURI().getPath();
                respond(exchange, DISTRIBUTIONS);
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
                3,
                Duration.ofMillis(5));
        return new FoojayJdkCatalog(
                http,
                new CatalogProperties(baseUrl, "http://unused", "http://unused", null, null));
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, data.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(data);
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> values = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return values;
        }
        for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            String value = pair.length > 1
                    ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
                    : "";
            values.put(key, value);
        }
        return values;
    }
}
