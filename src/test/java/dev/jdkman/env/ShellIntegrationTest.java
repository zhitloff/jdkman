package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.jdkman.domain.Platform;
import dev.jdkman.store.Paths;

class ShellIntegrationTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private ShellIntegration integration;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        integration = new ShellIntegration(
                paths,
                Platform.detect("Linux", "x86_64"),
                Map.of("SHELL", "/bin/zsh"));
    }

    @Test
    void generatesPosixEnvironment() {
        String script = integration.generateEnv(Shell.SH);

        assertThat(script)
                .contains("JDKMAN_HOME")
                .contains("current")
                .contains("current-maven")
                .contains("current-gradle")
                .contains("export JAVA_HOME=")
                .contains("jdkman()")
                .contains("command jdkman");
    }

    @Test
    void generatesPowerShellEnvironment() {
        String script = integration.generateEnv(Shell.POWERSHELL);

        assertThat(script)
                .contains("$env:JAVA_HOME")
                .contains("Test-Path")
                .contains("function global:jdkman")
                .contains("Get-Command jdkman");
    }

    @Test
    void generatesCmdEnvironment() {
        String script = integration.generateEnv(Shell.CMD);

        assertThat(script)
                .contains("set \"JAVA_HOME=")
                .contains("current")
                .contains("MAVEN_HOME")
                .contains("GRADLE_HOME");
    }

    @Test
    void generatesActivateOnExit() {
        String script = integration.generateActivate(Shell.SH);

        assertThat(script)
                .contains("activate-on-exit")
                .contains("JDKMAN_SAVED_JAVA_HOME")
                .contains("export JAVA_HOME=");
    }

    @Test
    void writesAndClearsScripts() throws Exception {
        integration.writeEnvScripts();
        integration.writeActivate(Shell.SH);

        assertThat(integration.envFile(Shell.SH)).exists();
        assertThat(integration.envFile(Shell.POWERSHELL)).exists();
        assertThat(integration.envFile(Shell.CMD)).exists();
        assertThat(integration.activateFile(Shell.SH)).exists();

        integration.clearActivate(Shell.SH);
        assertThat(integration.activateFile(Shell.SH)).doesNotExist();
    }

    @Test
    void installsIntoProfileIdempotently() throws Exception {
        Path profile = tmp.resolve("profile");
        Files.writeString(profile, "existing\n");

        integration.installIntoProfile(Shell.SH, profile);
        String first = Files.readString(profile);
        assertThat(first).contains("existing", ShellIntegration.START_MARKER);
        assertThat(first.split(java.util.regex.Pattern.quote(ShellIntegration.START_MARKER), -1).length - 1)
                .isEqualTo(1);
        assertThat(profile.resolveSibling("profile.jdkman.bak")).exists();
        assertThat(integration.profileHasBlock(Shell.SH, profile)).isTrue();

        integration.installIntoProfile(Shell.SH, profile);
        String second = Files.readString(profile);
        assertThat(second.split(java.util.regex.Pattern.quote(ShellIntegration.START_MARKER), -1).length - 1)
                .isEqualTo(1);

        integration.uninstallFromProfile(Shell.SH, profile);
        String third = Files.readString(profile);
        assertThat(third).contains("existing");
        assertThat(third).doesNotContain(ShellIntegration.START_MARKER);
    }

    @Test
    void createsMissingProfile() throws Exception {
        Path profile = tmp.resolve("nested/profile");

        integration.installIntoProfile(Shell.SH, profile);

        assertThat(profile).exists();
        assertThat(Files.readString(profile)).contains(ShellIntegration.START_MARKER);
    }

    @Test
    void escapesQuotesInPaths() {
        Paths quoted = new Paths(tmp.resolve("home with 'quote"));
        ShellIntegration special = new ShellIntegration(
                quoted,
                Platform.detect("Linux", "x86_64"),
                Map.of("SHELL", "/bin/zsh"));

        assertThat(special.generateEnv(Shell.SH)).contains("'\\''");
    }

    @Test
    void selectsDefaultProfile() {
        assertThat(integration.defaultProfile(Shell.SH))
                .map(Path::toString)
                .hasValueSatisfying(value -> assertThat(value).endsWith(".zshrc"));

        ShellIntegration bash = new ShellIntegration(
                paths,
                Platform.detect("Linux", "x86_64"),
                Map.of("SHELL", "/bin/bash"));
        assertThat(bash.defaultProfile(Shell.SH))
                .map(Path::toString)
                .hasValueSatisfying(value -> assertThat(value).endsWith(".bashrc"));
    }
}
