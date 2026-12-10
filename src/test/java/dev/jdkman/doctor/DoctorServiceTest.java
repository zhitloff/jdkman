package dev.jdkman.doctor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.domain.Platform;
import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.PathList;
import dev.jdkman.env.ShellIntegration;
import dev.jdkman.env.TestEnvSupport;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.store.Config;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;

class DoctorServiceTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private ConfigStore configs;
    private JdkStore jdks;
    private ToolStore tools;
    private TestEnvSupport.FakeLinkManager links;
    private GlobalEnv global;
    private ToolEnv toolEnv;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        json = new JsonFiles(JsonMapper.builder().build());
        configs = new ConfigStore(paths, json);
        jdks = new JdkStore(paths, json);
        tools = new ToolStore(paths, json);
        links = new TestEnvSupport.FakeLinkManager();
        TestEnvSupport.MemoryEnvStore env = new TestEnvSupport.MemoryEnvStore(false);
        global = new GlobalEnv(paths, json, links, env, new PathList(false));
        toolEnv = new ToolEnv(paths, json, links, env, new PathList(false));
    }

    @Test
    void cleanEnvironmentHasNoWarnings() throws Exception {
        DoctorReport report = service(Map.of(
                "SHELL", "/bin/zsh",
                "JDKMAN_SHELL", "sh",
                "PATH", "")).report();

        assertThat(report.warnings()).isEmpty();
        assertThat(report.shell()).isEqualTo("sh (active)");
        assertThat(report.appVersion()).isNotBlank();
        assertThat(report.runtimeVersion()).startsWith("27");
    }

    @Test
    void warnsWhenShellIntegrationIsMissing() throws Exception {
        DoctorReport report = service(Map.of("SHELL", "/bin/zsh", "PATH", "")).report();

        assertThat(report.shell()).contains("not integrated");
        assertThat(report.warnings()).anyMatch(w -> w.contains("shell integration"));
    }

    @Test
    void warnsWhenDefaultJdkIsMissing() throws Exception {
        configs.save(Config.empty().withDefault("temurin-21"));

        DoctorReport report = service(Map.of(
                "JDKMAN_SHELL", "sh",
                "PATH", "")).report();

        assertThat(report.warnings()).anyMatch(w -> w.contains("default JDK"));
    }

    @Test
    void warnsWhenExternalJavaIsOnPath() throws Exception {
        Path bin = Files.createDirectories(tmp.resolve("external/bin"));
        Path java = bin.resolve(Platform.current().javaExecutable());
        Files.writeString(java, "x");

        DoctorReport report = service(Map.of(
                "JDKMAN_SHELL", "sh",
                "PATH", bin.toString())).report();

        assertThat(report.externalJava()).isEqualTo(java.toString());
        assertThat(report.warnings()).anyMatch(w -> w.contains("external java"));
    }

    @Test
    void warnsWhenCurrentLinkIsMissing() throws Exception {
        global.save(new GlobalEnv.State(
                true,
                "temurin-21",
                paths.currentHome().toString(),
                paths.currentHome().resolve("bin").toString(),
                null,
                false,
                0));

        DoctorReport report = service(Map.of(
                "JDKMAN_SHELL", "sh",
                "PATH", "")).report();

        assertThat(report.global().enabled()).isTrue();
        assertThat(report.global().linkExists()).isFalse();
        assertThat(report.warnings()).anyMatch(w -> w.contains("current JDK link"));
    }

    @Test
    void warnsWhenToolDefaultIsMissing() throws Exception {
        configs.save(Config.empty().withTool("maven", "3.9.11"));

        DoctorReport report = service(Map.of(
                "JDKMAN_SHELL", "sh",
                "PATH", "")).report();

        assertThat(report.warnings()).anyMatch(w -> w.contains("default maven"));
    }

    @Test
    void rowsContainDiagnostics() throws Exception {
        DoctorReport report = service(Map.of("PATH", "")).report();

        assertThat(report.rows(false))
                .anyMatch(row -> row.contains("Data home"))
                .anyMatch(row -> row.contains("Vendors config"))
                .anyMatch(row -> row.contains("vendors.json"))
                .anyMatch(row -> row.contains("Default JDK"))
                .anyMatch(row -> row.contains("Warnings:"));
    }

    private DoctorService service(Map<String, String> environment) {
        ShellIntegration shells = new ShellIntegration(
                paths,
                Platform.detect("Linux", "x86_64"),
                environment);
        return new DoctorService(paths, configs, jdks, tools, global, toolEnv, shells, environment);
    }
}
