package dev.jdkman.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PathsTest {

    @TempDir
    Path tmp;

    @Test
    void resolvesDefaultHome() {
        Paths paths = Paths.resolveFrom(null, tmp.toString());

        assertThat(paths.home()).isEqualTo(tmp.resolve(".jdkman").toAbsolutePath().normalize());
    }

    @Test
    void blankHomeFallsBackToDefault() {
        Paths paths = Paths.resolveFrom("  ", tmp.toString());

        assertThat(paths.home()).isEqualTo(tmp.resolve(".jdkman").toAbsolutePath().normalize());
    }

    @Test
    void resolvesCustomHome() {
        Path custom = tmp.resolve("custom");

        Paths paths = Paths.resolveFrom(custom.toString(), tmp.toString());

        assertThat(paths.home()).isEqualTo(custom.toAbsolutePath().normalize());
    }

    @Test
    void ensureCreatesDirectoryTree() {
        Paths paths = new Paths(tmp.resolve("home"));

        paths.ensure();

        assertThat(paths.home()).isDirectory();
        assertThat(paths.jdks()).isDirectory();
        assertThat(paths.tools()).isDirectory();
        assertThat(paths.downloads()).isDirectory();
        assertThat(paths.bin()).isDirectory();
        assertThat(paths.cache()).isDirectory();
        assertThat(paths.logs()).isDirectory();
        assertThat(paths.shell()).isDirectory();
    }

    @Test
    void exposesFilesAndCurrentLinks() {
        Paths paths = new Paths(tmp.resolve("home"));

        assertThat(paths.configFile()).isEqualTo(paths.home().resolve("config.json"));
        assertThat(paths.globalFile()).isEqualTo(paths.home().resolve("global.json"));
        assertThat(paths.toolenvFile()).isEqualTo(paths.home().resolve("toolenv.json"));
        assertThat(paths.currentHome()).isEqualTo(paths.home().resolve("current"));
        assertThat(paths.currentTool("maven")).isEqualTo(paths.home().resolve("current-maven"));
        assertThat(paths.toolDir("gradle")).isEqualTo(paths.tools().resolve("gradle"));
    }

    @Test
    void detectsPathsUnderHome() {
        Paths paths = new Paths(tmp.resolve("home"));

        assertThat(paths.isUnder(paths.jdks().resolve("temurin-21"))).isTrue();
        assertThat(paths.isUnder(tmp.resolve("elsewhere"))).isFalse();
        assertThat(paths.isUnder(null)).isFalse();
    }
}
