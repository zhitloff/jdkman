package dev.jdkman.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.domain.VersionSpec;

class JdkStoreTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private JdkStore store;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        paths.ensure();
        json = new JsonFiles(JsonMapper.builder().build());
        store = new JdkStore(paths, json);
    }

    @Test
    void listSortsByVersionDescending() {
        writeJdk("temurin-17.0.1+1", "temurin", "17.0.1+1");
        writeJdk("temurin-21.0.1+1", "temurin", "21.0.1+1");
        writeJdk("temurin-21.0.2+1", "temurin", "21.0.2+1");

        assertThat(store.list())
                .extracting(InstalledJdk::id)
                .containsExactly(
                        "temurin-21.0.2+1",
                        "temurin-21.0.1+1",
                        "temurin-17.0.1+1");
    }

    @Test
    void listInfersMetadataFromDirectoryName() throws Exception {
        Files.createDirectories(paths.jdks().resolve("temurin-21.0.13.1+2"));

        InstalledJdk jdk = store.list().getFirst();

        assertThat(jdk.id()).isEqualTo("temurin-21.0.13.1+2");
        assertThat(jdk.distro()).isEqualTo("temurin");
        assertThat(jdk.javaVersion()).isEqualTo("21.0.13.1+2");
    }

    @Test
    void listReadsLegacyMetaFile() throws Exception {
        Path dir = paths.jdks().resolve("zulu-17.0.13");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(JdkStore.LEGACY_META_FILE), """
                {"id":"zulu-17.0.13","distro":"zulu","java_version":"17.0.13"}
                """);

        InstalledJdk jdk = store.list().getFirst();

        assertThat(jdk.distro()).isEqualTo("zulu");
        assertThat(jdk.javaVersion()).isEqualTo("17.0.13");
    }

    @Test
    void findUsesDistroAndNumericPrefix() {
        writeJdk("temurin-21.0.1+1", "temurin", "21.0.1+1");
        writeJdk("temurin-21.0.2+1", "temurin", "21.0.2+1");
        writeJdk("zulu-21.0.3+1", "zulu", "21.0.3+1");

        assertThat(store.find(new VersionSpec("temurin", "21")))
                .map(InstalledJdk::id)
                .contains("temurin-21.0.2+1");
        assertThat(store.find(new VersionSpec(null, "21")))
                .map(InstalledJdk::id)
                .contains("zulu-21.0.3+1");
        assertThat(store.find(new VersionSpec("corretto", "21"))).isEmpty();
    }

    @Test
    void findsByIdAndPath() {
        writeJdk("temurin-21.0.1+1", "temurin", "21.0.1+1");
        Path path = paths.jdks().resolve("temurin-21.0.1+1");

        assertThat(store.byId("TEMURIN-21.0.1+1")).isPresent();
        assertThat(store.byPath(path)).isPresent();
        assertThat(store.byPath(tmp.resolve("elsewhere"))).isEmpty();
    }

    @Test
    void deleteRemovesDirectory() throws Exception {
        writeJdk("temurin-21.0.1+1", "temurin", "21.0.1+1");
        Path dir = paths.jdks().resolve("temurin-21.0.1+1");

        store.delete("temurin-21.0.1+1");

        assertThat(dir).doesNotExist();
    }

    @Test
    void deleteRejectsTraversalAndEmptyIds() {
        assertThatThrownBy(() -> store.delete("../outside"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.delete(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.delete("."))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void writeMetaRoundTrips() {
        Path dir = paths.jdks().resolve("temurin-21.0.1+1");
        InstalledJdk jdk = new InstalledJdk(
                "temurin-21.0.1+1",
                "temurin",
                "21.0.1+1",
                "sha256:abc",
                "https://example.invalid/jdk.tar.gz",
                Instant.parse("2026-01-01T00:00:00Z"),
                dir);

        store.writeMeta(jdk);

        InstalledJdk loaded = store.list().getFirst();
        assertThat(loaded.id()).isEqualTo(jdk.id());
        assertThat(loaded.installedAt()).isEqualTo(jdk.installedAt());
        assertThat(loaded.checksum()).isEqualTo(jdk.checksum());
        assertThat(loaded.path()).isEqualTo(dir);
    }

    @Test
    void splitIdKeepsEaVersionIntact() {
        assertThat(JdkStore.splitId("temurin-21.0.13.1+2"))
                .isEqualTo(new JdkStore.IdParts("temurin", "21.0.13.1+2"));
        assertThat(JdkStore.splitId("temurin-25-ea+36"))
                .isEqualTo(new JdkStore.IdParts("temurin", "25-ea+36"));
        assertThat(JdkStore.splitId("unknown"))
                .isEqualTo(new JdkStore.IdParts("unknown", ""));
    }

    @Test
    void detectsJdkHome() throws Exception {
        Path dir = paths.jdks().resolve("temurin-21.0.1+1");
        Files.createDirectories(dir.resolve("bin"));
        Files.writeString(dir.resolve("bin/java"), "");

        assertThat(store.isJdkHome(dir)).isTrue();
        assertThat(store.isJdkHome(tmp.resolve("empty"))).isFalse();
    }

    private void writeJdk(String id, String distro, String version) {
        Path dir = paths.jdks().resolve(id);
        json.writeAtomic(
                dir.resolve(JdkStore.META_FILE),
                new InstalledJdk(
                        id,
                        distro,
                        version,
                        null,
                        null,
                        Instant.parse("2026-01-01T00:00:00Z"),
                        null));
    }
}
