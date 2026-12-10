package dev.jdkman.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class JsonFilesTest {

    @TempDir
    Path tmp;

    private final JsonFiles json = new JsonFiles(JsonMapper.builder().build());

    @Test
    void writesAndReadsJson() throws Exception {
        Path file = tmp.resolve("nested/data.json");

        json.writeAtomic(file, new Sample("value"));

        assertThat(json.read(file, Sample.class)).contains(new Sample("value"));
        assertThat(Files.readString(file))
                .contains("\"name\"")
                .contains("\"value\"");
    }

    @Test
    void missingFileReturnsEmpty() {
        assertThat(json.read(tmp.resolve("missing.json"), Sample.class)).isEmpty();
    }

    @Test
    void invalidJsonThrows() throws Exception {
        Path file = tmp.resolve("broken.json");
        Files.writeString(file, "{oops");

        assertThatThrownBy(() -> json.read(file, Sample.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("broken.json");
    }

    @Test
    void atomicWriteLeavesNoTemporaryFile() {
        Path file = tmp.resolve("config.json");

        json.writeAtomic(file, new Sample("value"));

        assertThat(file).exists();
        assertThat(tmp.resolve("config.json.tmp")).doesNotExist();
    }

    private record Sample(String name) {
    }
}
