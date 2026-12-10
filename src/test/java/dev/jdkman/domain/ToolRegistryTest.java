package dev.jdkman.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ToolRegistryTest {

    private static final Platform LINUX = new Platform("linux", "x64", "tar.gz");
    private static final Platform WINDOWS = new Platform("windows", "x64", "zip");

    @Test
    void mavenHasExpectedMetadata() {
        Tool maven = ToolRegistry.lookup("maven", LINUX).orElseThrow();

        assertThat(maven.id()).isEqualTo("maven");
        assertThat(maven.executable()).isEqualTo("mvn");
        assertThat(maven.homeEnv()).isEqualTo("MAVEN_HOME");
        assertThat(maven.extraEnv()).contains("M2_HOME");
    }

    @Test
    void gradleUsesBatOnWindows() {
        assertThat(ToolRegistry.lookup("gradle", WINDOWS).orElseThrow().executable())
                .isEqualTo("gradle.bat");
        assertThat(ToolRegistry.lookup("maven", WINDOWS).orElseThrow().executable())
                .isEqualTo("mvn.cmd");
    }

    @Test
    void lookupIsCaseInsensitive() {
        assertThat(ToolRegistry.lookup("MAVEN", LINUX)).isPresent();
    }

    @Test
    void unknownToolIsEmpty() {
        assertThat(ToolRegistry.lookup("ant", LINUX)).isEmpty();
    }

    @Test
    void exposesBothTools() {
        assertThat(ToolRegistry.names()).containsExactly("maven", "gradle");
        assertThat(ToolRegistry.all(LINUX)).hasSize(2);
    }
}
