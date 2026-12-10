package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@DisabledOnOs(OS.WINDOWS)
class UnixLinkManagerTest {

    @TempDir
    Path tmp;

    private final UnixLinkManager links = new UnixLinkManager(new PathList(false));

    @Test
    void createsUpdatesAndRemovesSymlink() throws Exception {
        Path first = Files.createDirectories(tmp.resolve("jdks/first"));
        Path second = Files.createDirectories(tmp.resolve("jdks/second"));
        Path link = tmp.resolve("current");

        links.ensure(link, first);
        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(links.target(link)).contains(first.toAbsolutePath().normalize());
        assertThat(links.isLink(link)).isTrue();

        links.ensure(link, second);
        assertThat(links.target(link)).contains(second.toAbsolutePath().normalize());

        links.remove(link);
        assertThat(Files.exists(link)).isFalse();
    }

    @Test
    void refusesToReplaceRegularFile() throws Exception {
        Path target = Files.createDirectories(tmp.resolve("jdk"));
        Path link = tmp.resolve("current");
        Files.writeString(link, "not a link");

        assertThatThrownBy(() -> links.ensure(link, target))
                .isInstanceOf(java.io.IOException.class)
                .hasMessageContaining("not a symlink");
    }

    @Test
    void removeIgnoresMissingLinkButRefusesFile() throws Exception {
        Path link = tmp.resolve("current");
        links.remove(link);

        Files.writeString(link, "file");
        assertThatThrownBy(() -> links.remove(link))
                .isInstanceOf(java.io.IOException.class)
                .hasMessageContaining("not a symlink");
    }

    @Test
    void rejectsMissingTarget() {
        assertThatThrownBy(() -> links.ensure(tmp.resolve("current"), tmp.resolve("missing")))
                .isInstanceOf(java.io.IOException.class)
                .hasMessageContaining("not a directory");
    }
}
