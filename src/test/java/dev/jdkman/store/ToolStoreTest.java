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

class ToolStoreTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private ToolStore store;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        paths.ensure();
        json = new JsonFiles(JsonMapper.builder().build());
        store = new ToolStore(paths, json);
    }

    @Test
    void listSortsByVersionDescending() {
        writeTool("maven", "3.9.11");
        writeTool("maven", "3.9.12");
        writeTool("maven", "3.8.8");

        assertThat(store.list("maven"))
                .extracting(InstalledTool::version)
                .containsExactly("3.9.12", "3.9.11", "3.8.8");
    }

    @Test
    void missingToolDirectoryReturnsEmpty() {
        assertThat(store.list("gradle")).isEmpty();
    }

    @Test
    void findPrefersExactVersion() {
        writeTool("maven", "3.9.11");
        writeTool("maven", "3.9.12");

        assertThat(store.find("maven", "3.9.11"))
                .map(InstalledTool::version)
                .contains("3.9.11");
        assertThat(store.find("maven", "3.9"))
                .map(InstalledTool::version)
                .contains("3.9.12");
        assertThat(store.find("maven", "4")).isEmpty();
    }

    @Test
    void unknownToolThrows() {
        assertThatThrownBy(() -> store.list("ant"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ant");
    }

    @Test
    void deleteRemovesVersionDirectory() throws Exception {
        writeTool("gradle", "9.2.1");
        Path dir = paths.toolDir("gradle").resolve("9.2.1");

        store.delete("gradle", "9.2.1");

        assertThat(dir).doesNotExist();
    }

    @Test
    void deleteRejectsTraversal() {
        assertThatThrownBy(() -> store.delete("maven", "../outside"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.delete("maven", ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsLegacyMetaFile() throws Exception {
        Path dir = paths.toolDir("maven").resolve("3.9.11");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(ToolStore.LEGACY_META_FILE), """
                {"tool":"maven","version":"3.9.11","id":"3.9.11"}
                """);

        InstalledTool item = store.list("maven").getFirst();

        assertThat(item.version()).isEqualTo("3.9.11");
        assertThat(item.tool()).isEqualTo("maven");
    }

    @Test
    void writeMetaRoundTrips() {
        Path dir = paths.toolDir("maven").resolve("3.9.11");
        InstalledTool item = new InstalledTool(
                "maven",
                "3.9.11",
                "3.9.11",
                "https://example.invalid/maven.zip",
                "sha512:abc",
                Instant.parse("2026-01-01T00:00:00Z"),
                dir);

        store.writeMeta(item);

        InstalledTool loaded = store.list("maven").getFirst();
        assertThat(loaded.installedAt()).isEqualTo(item.installedAt());
        assertThat(loaded.checksum()).isEqualTo(item.checksum());
        assertThat(loaded.path()).isEqualTo(dir);
    }

    @Test
    void directoryValidatesVersion() {
        assertThat(store.directory("maven", "3.9.11"))
                .isEqualTo(paths.toolDir("maven").resolve("3.9.11"));
        assertThatThrownBy(() -> store.directory("maven", "a/b"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void writeTool(String tool, String version) {
        Path dir = paths.toolDir(tool).resolve(version);
        json.writeAtomic(
                dir.resolve(ToolStore.META_FILE),
                new InstalledTool(
                        tool,
                        version,
                        version,
                        null,
                        null,
                        Instant.parse("2026-01-01T00:00:00Z"),
                        null));
    }
}
