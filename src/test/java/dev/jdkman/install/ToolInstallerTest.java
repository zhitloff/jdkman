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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.ToolCatalog;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.Checksum;
import dev.jdkman.fetch.ChecksumMismatchException;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.HttpFetcher;
import dev.jdkman.store.InstalledTool;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;
import dev.jdkman.testsupport.TestArchives;

class ToolInstallerTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private ToolInstaller installer;
    private HttpServer server;
    private final AtomicInteger downloads = new AtomicInteger();
    private byte[] archive;
    private String sha256;
    private String downloadUrl;
    private String checksumUrl;

    @BeforeEach
    void setUp() throws Exception {
        paths = new Paths(tmp.resolve("home"));
        json = new JsonFiles(JsonMapper.builder().build());
        archive = TestArchives.zip(Map.of(
                "apache-maven-3.9.11/bin/mvn", "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8),
                "apache-maven-3.9.11/README", "readme\n".getBytes(StandardCharsets.UTF_8)));
        sha256 = Checksum.hash(archive, "sha256");

        var client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        var mapper = JsonMapper.builder().build();
        var http = new HttpFetcher(
                client, mapper, "jdkman/test", Duration.ofSeconds(5), 3, Duration.ofMillis(5));
        var downloader = new Downloader(
                client, "jdkman/test", Duration.ofSeconds(5), 3, Duration.ofMillis(5));

        ToolCatalog noVersions = () -> List.of();
        ToolCatalog maven = this::mavenVersions;
        var registry = new ToolCatalogRegistry(maven, noVersions);
        installer = new ToolInstaller(
                paths,
                registry,
                downloader,
                new ArchiveExtractor(),
                json,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                new ChecksumResolver(http));
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void plansAndInstallsMaven() throws Exception {
        serveArchive();
        downloadUrl = baseUrl() + "/maven.zip";
        checksumUrl = baseUrl() + "/maven.zip.sha256.txt";

        ToolPlan plan = installer.plan("maven", "3.9");
        assertThat(plan.destination()).isEqualTo(paths.toolDir("maven").resolve("3.9.11"));
        assertThat(plan.filename()).isEqualTo("apache-maven-3.9.11-bin.zip");
        assertThat(plan.cached()).isFalse();

        InstalledTool installed = installer.execute(
                plan, false, new CancellationToken(), null);

        assertThat(installed.version()).isEqualTo("3.9.11");
        assertThat(plan.destination().resolve("bin/mvn")).exists();
        assertThat(plan.destination().resolve(ToolStore.META_FILE)).exists();
        assertThat(plan.archive()).exists();
        assertThat(new ToolStore(paths, json).list("maven"))
                .extracting(InstalledTool::version)
                .containsExactly("3.9.11");
    }

    @Test
    void usesCachedArchiveWithoutDownload() throws Exception {
        Files.createDirectories(paths.downloads());
        Files.write(paths.downloads().resolve("apache-maven-3.9.11-bin.zip"), archive);
        downloadUrl = "http://unused.invalid/maven.zip";
        checksumUrl = null;

        ToolPlan plan = installer.plan("maven", "3.9");
        assertThat(plan.cached()).isTrue();

        installer.execute(plan, false, new CancellationToken(), null);

        assertThat(downloads.get()).isZero();
        assertThat(plan.destination().resolve("bin/mvn")).exists();
    }

    @Test
    void rejectsAlreadyInstalledWithoutForce() throws Exception {
        serveArchive();
        downloadUrl = baseUrl() + "/maven.zip";
        checksumUrl = baseUrl() + "/maven.zip.sha256.txt";

        ToolPlan first = installer.plan("maven", "3.9");
        installer.execute(first, false, new CancellationToken(), null);

        ToolPlan second = installer.plan("maven", "3.9");
        assertThat(second.installed()).isTrue();
        assertThatThrownBy(() -> installer.execute(
                second, false, new CancellationToken(), null))
                .isInstanceOf(InstallException.class)
                .hasMessageContaining("already installed");

        installer.execute(second, true, new CancellationToken(), null);
        assertThat(second.destination().resolve("bin/mvn")).exists();
    }

    @Test
    void checksumMismatchLeavesNoInstall() throws Exception {
        serveArchive();
        downloadUrl = baseUrl() + "/maven.zip";
        checksumUrl = null;
        // Use an inline wrong checksum through a dedicated catalog below.
        ToolVersion wrong = version("3.9.11", downloadUrl, "0".repeat(64), "sha256", null);
        ToolCatalogRegistry registry = new ToolCatalogRegistry(() -> List.of(wrong), () -> List.of());
        installer = new ToolInstaller(
                paths,
                registry,
                downloader(),
                new ArchiveExtractor(),
                json,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                checksumResolver());

        ToolPlan finalPlan = installer.plan("maven", "3.9");
        assertThatThrownBy(() -> installer.execute(
                finalPlan, false, new CancellationToken(), null))
                .isInstanceOf(ChecksumMismatchException.class);
        assertThat(finalPlan.destination()).doesNotExist();
        assertThat(finalPlan.archive()).doesNotExist();
    }

    private List<ToolVersion> mavenVersions() {
        return List.of(version(
                "3.9.11",
                downloadUrl,
                checksumUrl == null ? sha256 : null,
                "sha256",
                checksumUrl));
    }

    private static ToolVersion version(
            String version,
            String download,
            String checksum,
            String checksumType,
            String checksumUrl) {
        return new ToolVersion(
                version,
                "stable",
                download,
                checksumUrl,
                checksum,
                checksumType,
                "apache-maven-" + version + "-bin.zip",
                null);
    }

    private Downloader downloader() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        return new Downloader(
                client, "jdkman/test", Duration.ofSeconds(5), 3, Duration.ofMillis(5));
    }

    private ChecksumResolver checksumResolver() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        return new ChecksumResolver(new HttpFetcher(
                client,
                JsonMapper.builder().build(),
                "jdkman/test",
                Duration.ofSeconds(5),
                3,
                Duration.ofMillis(5)));
    }

    private void serveArchive() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/maven.zip", exchange -> {
            try {
                downloads.incrementAndGet();
                exchange.sendResponseHeaders(200, archive.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(archive);
                }
            } catch (IOException ignored) {
                // Tests intentionally abort some transfers.
            } finally {
                exchange.close();
            }
        });
        server.createContext("/maven.zip.sha256.txt", exchange -> {
            try {
                byte[] body = (sha256 + "  maven.zip\n").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
