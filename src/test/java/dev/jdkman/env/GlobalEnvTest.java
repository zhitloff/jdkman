package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

class GlobalEnvTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        json = new JsonFiles(JsonMapper.builder().build());
    }

    @Test
    void enablesAndDisablesOnUnix() throws Exception {
        InstalledJdk jdk = jdk();
        TestEnvSupport.FakeLinkManager links = new TestEnvSupport.FakeLinkManager();
        TestEnvSupport.MemoryEnvStore env = new TestEnvSupport.MemoryEnvStore(false);
        GlobalEnv global = new GlobalEnv(paths, json, links, env, new PathList(false));

        GlobalEnv.Status status = global.enable(jdk);

        assertThat(links.target(paths.currentHome())).contains(jdk.path());
        assertThat(paths.globalFile()).exists();
        assertThat(status.enabled()).isTrue();
        assertThat(status.jdkId()).isEqualTo(jdk.id());
        assertThat(status.pathHasEntry()).isTrue();
        assertThat(status.linkExists()).isTrue();

        global.disable();

        assertThat(links.target(paths.currentHome())).isEmpty();
        assertThat(paths.globalFile()).doesNotExist();
    }

    @Test
    void writesAndRestoresUserEnvironmentOnWindows() throws Exception {
        InstalledJdk jdk = jdk();
        TestEnvSupport.FakeLinkManager links = new TestEnvSupport.FakeLinkManager();
        TestEnvSupport.MemoryEnvStore env = new TestEnvSupport.MemoryEnvStore(true);
        env.put("JAVA_HOME", "C:\\Old", EnvValue.KIND_SZ);
        env.put("Path", "C:\\Windows;C:\\Tools", EnvValue.KIND_EXPAND_SZ);
        GlobalEnv global = new GlobalEnv(paths, json, links, env, new PathList(true));

        global.enable(jdk);

        String current = paths.currentHome().toString();
        String bin = paths.currentHome().resolve("bin").toString();
        assertThat(env.read("JAVA_HOME").value()).isEqualTo(current);
        assertThat(env.read("Path").value()).startsWith(bin + ";");
        GlobalEnv.State state = global.load();
        assertThat(state.savedJavaHomePresent()).isTrue();
        assertThat(state.savedJavaHome()).isEqualTo("C:\\Old");
        assertThat(state.savedJavaHomeKind()).isEqualTo(EnvValue.KIND_SZ);

        global.disable();

        assertThat(env.read("JAVA_HOME").value()).isEqualTo("C:\\Old");
        assertThat(env.read("Path").value()).isEqualTo("C:\\Windows;C:\\Tools");
    }

    @Test
    void inspectWithoutStateIsDisabled() throws Exception {
        GlobalEnv global = new GlobalEnv(
                paths,
                json,
                new TestEnvSupport.FakeLinkManager(),
                new TestEnvSupport.MemoryEnvStore(false),
                new PathList(false));

        GlobalEnv.Status status = global.inspect();

        assertThat(status.enabled()).isFalse();
        assertThat(status.linkExists()).isFalse();
        assertThat(status.jdkId()).isNull();
    }

    private InstalledJdk jdk() throws Exception {
        Path home = tmp.resolve("jdks/temurin-21.0.1+1");
        TestEnvSupport.writeJava(home);
        return new InstalledJdk(
                "temurin-21.0.1+1",
                "temurin",
                "21.0.1+1",
                null,
                null,
                Instant.parse("2026-01-01T00:00:00Z"),
                home);
    }
}
