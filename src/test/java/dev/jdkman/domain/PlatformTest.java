package dev.jdkman.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PlatformTest {

    @Test
    void detectsMacArm() {
        Platform platform = Platform.detect("Mac OS X", "aarch64");

        assertThat(platform.os()).isEqualTo("macos");
        assertThat(platform.arch()).isEqualTo("aarch64");
        assertThat(platform.archive()).isEqualTo("tar.gz");
        assertThat(platform.javaExecutable()).isEqualTo("java");
    }

    @Test
    void detectsLinuxAmd64() {
        Platform platform = Platform.detect("Linux", "amd64");

        assertThat(platform.os()).isEqualTo("linux");
        assertThat(platform.arch()).isEqualTo("x64");
        assertThat(platform.archive()).isEqualTo("tar.gz");
    }

    @Test
    void detectsWindows() {
        Platform platform = Platform.detect("Windows 11", "x86_64");

        assertThat(platform.os()).isEqualTo("windows");
        assertThat(platform.arch()).isEqualTo("x64");
        assertThat(platform.archive()).isEqualTo("zip");
        assertThat(platform.javaExecutable()).isEqualTo("java.exe");
    }

    @Test
    void mapsArm64ToAarch64() {
        assertThat(Platform.detect("Linux", "arm64").arch()).isEqualTo("aarch64");
    }

    @Test
    void currentPlatformHasValues() {
        Platform platform = Platform.current();

        assertThat(platform.os()).isNotBlank();
        assertThat(platform.arch()).isNotBlank();
        assertThat(platform.archive()).isIn("zip", "tar.gz");
    }
}
