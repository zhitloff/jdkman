package dev.jdkman.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JdkHomeFinderTest {

    @TempDir
    Path tmp;

    @Test
    void findsHomeBelowWrapperDirectory() throws Exception {
        Path home = tmp.resolve("jdk-21");
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin/java"), "x");

        assertThat(JdkHomeFinder.find(tmp)).isEqualTo(home);
    }

    @Test
    void findsMacBundleHome() throws Exception {
        Path bundle = tmp.resolve("jdk-21.0.13.1+2");
        Path home = bundle.resolve("Contents/Home");
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin/java"), "x");
        Files.createDirectories(bundle.resolve("Contents/MacOS"));
        Files.createDirectories(bundle.resolve("Contents/Resources"));
        Files.createDirectories(bundle.resolve("Contents/_CodeSignature"));

        assertThat(JdkHomeFinder.find(tmp)).isEqualTo(home);
    }

    @Test
    void failsWhenJavaIsMissing() {
        assertThatThrownBy(() -> JdkHomeFinder.find(tmp))
                .isInstanceOf(InstallException.class)
                .hasMessageContaining("java");
    }
}
