package dev.jdkman;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VersionInfoTest {

    @Test
    void versionIsAvailable() {
        assertThat(VersionInfo.version()).isNotBlank();
    }

    @Test
    void runtimeIsJava27() {
        assertThat(VersionInfo.runtimeVersion()).startsWith("27");
    }

    @Test
    void versionLineContainsApplicationAndRuntime() {
        assertThat(VersionInfo.versionLine())
                .contains("jdkman")
                .contains("Java 27");
    }
}
