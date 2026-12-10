package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class RegEnvStoreTest {

    @Test
    void readsValueAndKind() throws Exception {
        FakeRunner runner = new FakeRunner(command -> new ProcessResult(0, """
                HKEY_CURRENT_USER\\Environment
                    JAVA_HOME    REG_SZ    C:\\Java\\21
                """, ""));
        RegEnvStore store = new RegEnvStore(runner);

        EnvValue value = store.read("JAVA_HOME");

        assertThat(value.present()).isTrue();
        assertThat(value.value()).isEqualTo("C:\\Java\\21");
        assertThat(value.kind()).isEqualTo(EnvValue.KIND_SZ);
        assertThat(store.persistent()).isTrue();
    }

    @Test
    void readsExpandStringKind() throws Exception {
        RegEnvStore store = new RegEnvStore(new FakeRunner(command -> new ProcessResult(0, """
                    Path    REG_EXPAND_SZ    C:\\Windows;%JAVA_HOME%\\bin
                """, "")));

        assertThat(store.read("Path").kind()).isEqualTo(EnvValue.KIND_EXPAND_SZ);
    }

    @Test
    void missingValueIsAbsent() throws Exception {
        RegEnvStore store = new RegEnvStore(new FakeRunner(command -> new ProcessResult(1, "", "")));

        assertThat(store.read("JAVA_HOME").present()).isFalse();
    }

    @Test
    void writesAndDeletesWithRegCommands() throws Exception {
        FakeRunner runner = new FakeRunner(command -> new ProcessResult(0, "", ""));
        RegEnvStore store = new RegEnvStore(runner);

        store.write("JAVA_HOME", "C:\\Java", EnvValue.KIND_SZ);
        store.delete("JAVA_HOME");

        assertThat(runner.commands.get(0))
                .containsExactly("reg", "add", "HKCU\\Environment", "/v", "JAVA_HOME",
                        "/t", "REG_SZ", "/d", "C:\\Java", "/f");
        assertThat(runner.commands.get(1))
                .containsExactly("reg", "delete", "HKCU\\Environment", "/v", "JAVA_HOME", "/f");
    }

    private static final class FakeRunner implements ProcessRunner {
        private final Function<List<String>, ProcessResult> handler;
        private final List<List<String>> commands = new ArrayList<>();

        FakeRunner(Function<List<String>, ProcessResult> handler) {
            this.handler = handler;
        }

        @Override
        public ProcessResult run(List<String> command) throws IOException {
            commands.add(List.copyOf(command));
            return handler.apply(command);
        }
    }
}
