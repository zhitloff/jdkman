package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

import dev.jdkman.domain.Platform;

class ShellTest {

    private static final Platform LINUX = Platform.detect("Linux", "x86_64");
    private static final Platform WINDOWS = Platform.detect("Windows 11", "x86_64");

    @Test
    void detectsOverride() {
        assertThat(Shell.detect(LINUX, Map.of("JDKMAN_SHELL", "zsh"))).isEqualTo(Shell.SH);
        assertThat(Shell.detect(LINUX, Map.of("JDKMAN_SHELL", "powershell")))
                .isEqualTo(Shell.POWERSHELL);
        assertThat(Shell.detect(LINUX, Map.of("JDKMAN_SHELL", "cmd"))).isEqualTo(Shell.CMD);
    }

    @Test
    void detectsPowerShellFromModulePath() {
        assertThat(Shell.detect(LINUX, Map.of("PSModulePath", "/x"))).isEqualTo(Shell.POWERSHELL);
    }

    @Test
    void detectsUnixShell() {
        assertThat(Shell.detect(LINUX, Map.of("SHELL", "/bin/zsh"))).isEqualTo(Shell.SH);
        assertThat(Shell.detect(LINUX, Map.of("SHELL", "/bin/bash"))).isEqualTo(Shell.SH);
    }

    @Test
    void detectsCmd() {
        assertThat(Shell.detect(WINDOWS, Map.of("COMSPEC", "C:\\Windows\\System32\\cmd.exe")))
                .isEqualTo(Shell.CMD);
    }

    @Test
    void platformFallback() {
        assertThat(Shell.detect(LINUX, Map.of())).isEqualTo(Shell.SH);
        assertThat(Shell.detect(WINDOWS, Map.of())).isEqualTo(Shell.POWERSHELL);
    }

    @Test
    void rejectsUnknownShell() {
        assertThatThrownBy(() -> Shell.fromName("fish"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
