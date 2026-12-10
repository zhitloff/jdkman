package dev.jdkman.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.jdkman.domain.Tool;

class ToolHomeFinderTest {

    private static final Tool MAVEN = new Tool(
            "maven", "Maven", "MAVEN_HOME", List.of("M2_HOME"), "mvn", "bin", "");

    @TempDir
    Path tmp;

    @Test
    void findsHomeBelowWrapperDirectory() throws Exception {
        Path home = tmp.resolve("apache-maven-3.9.11");
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin/mvn"), "x");

        assertThat(ToolHomeFinder.find(tmp, MAVEN)).isEqualTo(home);
    }

    @Test
    void acceptsBaseExecutableForWindowsTool() throws Exception {
        Tool windowsMaven = new Tool(
                "maven", "Maven", "MAVEN_HOME", List.of(), "mvn.cmd", "bin", "");
        Path home = tmp.resolve("apache-maven-3.9.11");
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin/mvn"), "x");

        assertThat(ToolHomeFinder.find(tmp, windowsMaven)).isEqualTo(home);
    }

    @Test
    void failsWhenExecutableIsMissing() {
        assertThatThrownBy(() -> ToolHomeFinder.find(tmp, MAVEN))
                .isInstanceOf(InstallException.class)
                .hasMessageContaining("Maven");
    }
}
