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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.Distribution;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.JdkDetail;
import dev.jdkman.catalog.JdkLinks;
import dev.jdkman.catalog.JdkPackage;
import dev.jdkman.catalog.SearchOptions;
import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.Checksum;
import dev.jdkman.fetch.ChecksumMismatchException;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.HttpFetcher;
import dev.jdkman.fetch.ProgressEvent;
import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;
import dev.jdkman.testsupport.TestArchives;

class JdkInstallerTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private FakeJdkCatalog catalog;
    private JdkInstaller installer;
    private HttpServer server;
    private final AtomicInteger downloads = new AtomicInteger();
    private byte[] archive;
    private String sha256;

    @BeforeEach
    void setUp() throws Exception {
        paths = new Paths(tmp.resolve("home"));
        json = new JsonFiles(JsonMapper.builder().build());
        archive = TestArchives.zip(Map.of(
                "jdk-21/bin/java", "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8),
                "jdk-21/README", "readme\n".getBytes(StandardCharsets.UTF_8)));
        sha256 = Checksum.hash(archive, "sha256");

        var client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        var mapper = JsonMapper.builder().build();
        var http = new HttpFetcher(
                client, mapper, "jdkman/test", Duration.ofSeconds(5), 3, Duration.ofMillis(5));
        var downloader = new Downloader(
                client, "jdkman/test", Duration.ofSeconds(5), 3, Duration.ofMillis(5));

        catalog = new FakeJdkCatalog();
        installer = new JdkInstaller(
                paths,
                catalog,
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
    void plansJdkAndBuildsId() throws Exception {
        configure(serveArchive() + "/jdk.zip", sha256, "sha256", null);

        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));

        assertThat(plan.id()).isEqualTo("temurin-21.0.1+1");
        assertThat(plan.destination()).isEqualTo(paths.jdks().resolve(plan.id()));
        assertThat(plan.filename()).isEqualTo("jdk.zip");
        assertThat(plan.cached()).isFalse();
        assertThat(plan.installed()).isFalse();
        assertThat(catalog.requests).hasSize(1);
        assertThat(catalog.requests.getFirst().version()).isEqualTo("21");
    }

    @Test
    void plansSelectedPackageWithoutSearchingAgain() throws Exception {
        configure(serveArchive() + "/jdk.zip", sha256, "sha256", null);
        JdkPackage selected = catalog.packages.getFirst();

        JdkPlan plan = installer.plan(selected);

        assertThat(plan.id()).isEqualTo("temurin-21.0.1+1");
        assertThat(plan.pkg()).isSameAs(selected);
        assertThat(catalog.requests).isEmpty();
    }

    @Test
    void installsArchiveAndWritesMeta() throws Exception {
        configure(serveArchive() + "/jdk.zip", sha256, "sha256", null);
        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));
        List<ProgressEvent> events = new ArrayList<>();

        InstalledJdk installed = installer.execute(
                plan, false, new CancellationToken(), events::add);

        assertThat(installed.id()).isEqualTo(plan.id());
        assertThat(plan.destination().resolve("bin/java")).hasContent("#!/bin/sh\n");
        assertThat(plan.destination().resolve(JdkStore.META_FILE)).exists();
        assertThat(plan.archive()).exists();
        assertThat(new JdkStore(paths, json).list())
                .extracting(InstalledJdk::id)
                .containsExactly(plan.id());
        assertThat(events).extracting(ProgressEvent::phase)
                .contains("download", "extract", "done");
    }

    @Test
    void usesCachedArchiveWithoutDownload() throws Exception {
        Files.createDirectories(paths.downloads());
        Files.write(paths.downloads().resolve("jdk.zip"), archive);
        configure("http://unused.invalid/jdk.zip", sha256, "sha256", null);

        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));
        assertThat(plan.cached()).isTrue();

        installer.execute(plan, false, new CancellationToken(), null);

        assertThat(downloads.get()).isZero();
        assertThat(plan.destination().resolve("bin/java")).exists();
    }

    @Test
    void redownloadsCorruptCachedArchive() throws Exception {
        Files.createDirectories(paths.downloads());
        Files.writeString(paths.downloads().resolve("jdk.zip"), "bad");
        configure(serveArchive() + "/jdk.zip", sha256, "sha256", null);

        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));
        assertThat(plan.cached()).isTrue();

        installer.execute(plan, false, new CancellationToken(), null);

        assertThat(downloads.get()).isEqualTo(1);
        assertThat(Files.readAllBytes(plan.archive())).isEqualTo(archive);
    }

    @Test
    void checksumMismatchLeavesNoInstall() throws Exception {
        configure(serveArchive() + "/jdk.zip", "0".repeat(64), "sha256", null);
        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));

        assertThatThrownBy(() -> installer.execute(
                plan, false, new CancellationToken(), null))
                .isInstanceOf(ChecksumMismatchException.class);

        assertThat(plan.destination()).doesNotExist();
        assertThat(plan.archive()).doesNotExist();
    }

    @Test
    void rejectsAlreadyInstalledWithoutForce() throws Exception {
        configure(serveArchive() + "/jdk.zip", sha256, "sha256", null);
        JdkPlan first = installer.plan(new InstallRequest("temurin", "21", false, null));
        installer.execute(first, false, new CancellationToken(), null);

        JdkPlan second = installer.plan(new InstallRequest("temurin", "21", false, null));
        assertThat(second.installed()).isTrue();
        assertThatThrownBy(() -> installer.execute(
                second, false, new CancellationToken(), null))
                .isInstanceOf(InstallException.class)
                .hasMessageContaining("already installed");

        installer.execute(second, true, new CancellationToken(), null);
        assertThat(second.destination().resolve("bin/java")).exists();
    }

    @Test
    void resolvesChecksumFromUri() throws Exception {
        String base = serveArchive();
        configure(base + "/jdk.zip", "", null, base + "/jdk.zip.sha256.txt");

        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21", false, null));
        InstalledJdk installed = installer.execute(
                plan, false, new CancellationToken(), null);

        assertThat(installed.checksum()).isEqualTo("sha256:" + sha256);
    }

    @Test
    void fallsBackToMajorForFullVersion() throws Exception {
        configure("http://unused.invalid/jdk.zip", sha256, "sha256", null);
        JdkPackage pkg = pkg("21.0.5+1");
        catalog.packages = List.of(pkg);
        catalog.searchFunction = options -> options.version().equals("21.0.5")
                ? List.of()
                : List.of(pkg);

        JdkPlan plan = installer.plan(new InstallRequest("temurin", "21.0.5", false, null));

        assertThat(plan.id()).isEqualTo("temurin-21.0.5+1");
        assertThat(catalog.requests)
                .extracting(SearchOptions::version)
                .containsExactly("21.0.5", "21");
    }

    @Test
    void buildsSafeIds() {
        assertThat(JdkInstaller.makeId("temurin", "21.0.13.1+2"))
                .isEqualTo("temurin-21.0.13.1+2");
        assertThat(JdkInstaller.makeId("Zulu", "17.0.21+9"))
                .isEqualTo("zulu-17.0.21+9");
        assertThat(JdkInstaller.makeId("Semeru Certified", "21"))
                .isEqualTo("semeru_certified-21");
    }

    private void configure(String downloadUrl, String checksum, String checksumType, String checksumUri) {
        catalog.packages = List.of(pkg("21.0.1+1"));
        catalog.detail = new JdkDetail(
                "jdk.zip", downloadUrl, checksum, checksumType, checksumUri, null);
    }

    private JdkPackage pkg(String version) {
        return new JdkPackage(
                "pkg-1",
                "temurin",
                21,
                version,
                "ga",
                "lts",
                "jdk",
                "zip",
                "macos",
                "glibc",
                "aarch64",
                "jdk.zip",
                (long) archive.length,
                new JdkLinks(null, null));
    }

    private String serveArchive() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/jdk.zip", exchange -> {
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
        server.createContext("/jdk.zip.sha256.txt", exchange -> {
            try {
                byte[] body = (sha256 + "  jdk.zip\n").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static final class FakeJdkCatalog implements JdkCatalog {
        List<JdkPackage> packages = List.of();
        JdkDetail detail;
        Function<SearchOptions, List<JdkPackage>> searchFunction = options -> packages;
        final List<SearchOptions> requests = new ArrayList<>();

        @Override
        public List<JdkPackage> search(SearchOptions options) {
            requests.add(options);
            return searchFunction.apply(options);
        }

        @Override
        public JdkDetail detail(String id) {
            return detail;
        }

        @Override
        public List<Distribution> distributions() {
            return List.of();
        }
    }
}
