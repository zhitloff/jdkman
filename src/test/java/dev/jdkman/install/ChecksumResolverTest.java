package dev.jdkman.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.fetch.Checksum;
import dev.jdkman.fetch.ChecksumSpec;
import dev.jdkman.fetch.HttpFetcher;

class ChecksumResolverTest {

    private static final String DIGEST = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void resolvesInlineChecksum() throws Exception {
        ChecksumSpec spec = resolver().resolve(DIGEST, "sha256", null);

        assertThat(spec.present()).isTrue();
        assertThat(spec.algorithm()).isEqualTo("sha256");
        assertThat(spec.value()).isEqualTo(DIGEST);
        assertThat(resolver().checksumId(spec)).isEqualTo("sha256:" + DIGEST);
    }

    @Test
    void resolvesChecksumFileFromUrl() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/jdk.zip.sha256.txt", exchange -> {
            byte[] body = (DIGEST + "  jdk.zip\n").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
            exchange.close();
        });
        server.start();

        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/jdk.zip.sha256.txt";
        ChecksumSpec spec = resolver().resolve("", null, url);

        assertThat(spec.algorithm()).isEqualTo("sha256");
        assertThat(spec.value()).isEqualTo(DIGEST);
    }

    @Test
    void returnsNoneWhenChecksumIsMissing() throws Exception {
        assertThat(resolver().resolve("", null, null).present()).isFalse();
    }

    @Test
    void rejectsMalformedInlineChecksum() {
        assertThatThrownBy(() -> resolver().resolve("not-hex", "sha256", null))
                .isInstanceOf(InstallException.class)
                .hasMessageContaining("checksum");
    }

    private ChecksumResolver resolver() {
        HttpFetcher http = new HttpFetcher(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                3,
                Duration.ofMillis(5));
        return new ChecksumResolver(http);
    }

    @Test
    void knownDigestHelperIsConsistent() {
        assertThat(Checksum.hash("hello".getBytes(StandardCharsets.UTF_8), "sha256"))
                .isEqualTo(DIGEST);
    }
}
