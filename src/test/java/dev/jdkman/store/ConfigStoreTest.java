package dev.jdkman.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class ConfigStoreTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private ConfigStore store;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        store = new ConfigStore(paths, new JsonFiles(JsonMapper.builder().build()));
    }

    @Test
    void loadMissingReturnsEmptyConfig() {
        assertThat(store.load()).isEqualTo(Config.empty());
    }

    @Test
    void saveAndLoadRoundTrip() {
        Config config = Config.empty()
                .withDefault("temurin-21.0.1+1")
                .withDistro("zulu")
                .withTool("maven", "3.9.11");

        store.save(config);

        assertThat(store.load()).isEqualTo(config);
    }

    @Test
    void readsExpectedJsonFieldNames() throws Exception {
        Files.createDirectories(paths.home());
        Files.writeString(paths.configFile(), """
                {"default":"temurin-21","distro":"zulu","tools":{"maven":"3.9.11"}}
                """);

        Config config = store.load();

        assertThat(config.defaultJdk()).isEqualTo("temurin-21");
        assertThat(config.distro()).isEqualTo("zulu");
        assertThat(config.toolVersion("maven")).isEqualTo("3.9.11");
    }

    @Test
    void writesExpectedJsonFieldNames() throws Exception {
        store.save(Config.empty().withDefault("temurin-21"));

        String text = Files.readString(paths.configFile());
        assertThat(text).contains("\"default\"");
        assertThat(text).doesNotContain("defaultJdk");
    }

    @Test
    void defaultDistroIsTemurin() {
        assertThat(store.distro()).isEqualTo(ConfigStore.DEFAULT_DISTRO);
    }

    @Test
    void configuredDistroIsReturned() {
        store.save(Config.empty().withDistro("zulu"));

        assertThat(store.distro()).isEqualTo("zulu");
    }

    @Test
    void invalidJsonThrows() throws Exception {
        Files.createDirectories(paths.home());
        Files.writeString(paths.configFile(), "{oops");

        assertThatThrownBy(store::load)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("config.json");
    }

    @Test
    void saveCreatesParentsAndLeavesNoTemporaryFile() {
        store.save(Config.empty().withTool("gradle", "9.2.1"));

        assertThat(paths.configFile()).exists();
        assertThat(paths.configFile().resolveSibling("config.json.tmp")).doesNotExist();
    }

    @Test
    void configHelpersKeepOtherValues() {
        Config config = Config.empty()
                .withDefault("a")
                .withDistro("zulu")
                .withTool("maven", "3.9.11");

        assertThat(config.withoutDefault().defaultJdk()).isNull();
        assertThat(config.withoutDefault().distro()).isEqualTo("zulu");
        assertThat(config.withoutTool("maven").tools()).isEmpty();
        assertThat(config.toolVersion("gradle")).isNull();
    }
}
