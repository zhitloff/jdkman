package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

class ToolEnvTest {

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
    void enablesAndDisablesMavenOnUnix() throws Exception {
        Path maven = tmp.resolve("tools/maven/3.9.11");
        TestEnvSupport.writeExecutable(maven, "mvn");
        TestEnvSupport.FakeLinkManager links = new TestEnvSupport.FakeLinkManager();
        TestEnvSupport.MemoryEnvStore env = new TestEnvSupport.MemoryEnvStore(false);
        ToolEnv tools = new ToolEnv(paths, json, links, env, new PathList(false));

        ToolEnv.ToolStatus status = tools.enable("maven", "3.9.11", maven);

        assertThat(links.target(paths.currentTool("maven"))).contains(maven);
        assertThat(paths.toolenvFile()).exists();
        assertThat(status.enabled()).isTrue();
        assertThat(status.version()).isEqualTo("3.9.11");
        assertThat(status.pathHasEntry()).isTrue();

        tools.disable("maven");

        assertThat(links.target(paths.currentTool("maven"))).isEmpty();
        assertThat(tools.inspect("maven").enabled()).isFalse();
    }

    @Test
    void writesAndRestoresToolVariablesOnWindows() throws Exception {
        Path maven = tmp.resolve("tools/maven/3.9.11");
        TestEnvSupport.writeExecutable(maven, "mvn");
        TestEnvSupport.FakeLinkManager links = new TestEnvSupport.FakeLinkManager();
        TestEnvSupport.MemoryEnvStore env = new TestEnvSupport.MemoryEnvStore(true);
        env.put("MAVEN_HOME", "C:\\OldMaven", EnvValue.KIND_SZ);
        env.put("M2_HOME", "C:\\OldM2", EnvValue.KIND_SZ);
        env.put("Path", "C:\\Windows", EnvValue.KIND_EXPAND_SZ);
        ToolEnv tools = new ToolEnv(paths, json, links, env, new PathList(true));

        tools.enable("maven", "3.9.11", maven);

        String home = paths.currentTool("maven").toString();
        String bin = paths.currentTool("maven").resolve("bin").toString();
        assertThat(env.read("MAVEN_HOME").value()).isEqualTo(home);
        assertThat(env.read("M2_HOME").value()).isEqualTo(home);
        assertThat(env.read("Path").value()).startsWith(bin + ";");
        ToolEnv.ToolState state = tools.load().tools().get("maven");
        assertThat(state.saved()).containsKeys("MAVEN_HOME", "M2_HOME");

        tools.disable("maven");

        assertThat(env.read("MAVEN_HOME").value()).isEqualTo("C:\\OldMaven");
        assertThat(env.read("M2_HOME").value()).isEqualTo("C:\\OldM2");
        assertThat(env.read("Path").value()).isEqualTo("C:\\Windows");
    }

    @Test
    void inspectWithoutStateIsDisabled() throws Exception {
        ToolEnv tools = new ToolEnv(
                paths,
                json,
                new TestEnvSupport.FakeLinkManager(),
                new TestEnvSupport.MemoryEnvStore(false),
                new PathList(false));

        ToolEnv.ToolStatus status = tools.inspect("maven");

        assertThat(status.enabled()).isFalse();
        assertThat(status.linkExists()).isFalse();
    }
}
