package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WindowsLinkManagerTest {

    @TempDir
    Path tmp;

    @Test
    void ensureUsesMklinkJunction() throws Exception {
        Path target = Files.createDirectories(tmp.resolve("jdk"));
        Path link = tmp.resolve("current");
        FakeRunner runner = new FakeRunner(command -> new ProcessResult(0, "", ""));
        WindowsLinkManager links = new WindowsLinkManager(runner, new PathList(true));

        links.ensure(link, target);

        assertThat(runner.commands.getFirst()).containsExactly(
                "cmd", "/c", "mklink", "/J",
                link.toAbsolutePath().toString(),
                target.toAbsolutePath().toString());
    }

    @Test
    void removeUsesRmdir() throws Exception {
        Path link = Files.createDirectories(tmp.resolve("current"));
        FakeRunner runner = new FakeRunner(command -> new ProcessResult(0, "", ""));
        WindowsLinkManager links = new WindowsLinkManager(runner, new PathList(true));

        links.remove(link);

        assertThat(runner.commands.getFirst()).containsExactly(
                "cmd", "/c", "rmdir", link.toAbsolutePath().toString());
    }

    @Test
    void rejectsMissingTarget() {
        WindowsLinkManager links = new WindowsLinkManager(
                new FakeRunner(command -> new ProcessResult(0, "", "")),
                new PathList(true));

        assertThatThrownBy(() -> links.ensure(tmp.resolve("current"), tmp.resolve("missing")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not a directory");
    }

    private static final class FakeRunner implements ProcessRunner {
        private final Function<List<String>, ProcessResult> handler;
        private final List<List<String>> commands = new ArrayList<>();

        FakeRunner(Function<List<String>, ProcessResult> handler) {
            this.handler = handler;
        }

        @Override
        public ProcessResult run(List<String> command) {
            commands.add(List.copyOf(command));
            return handler.apply(command);
        }
    }
}
