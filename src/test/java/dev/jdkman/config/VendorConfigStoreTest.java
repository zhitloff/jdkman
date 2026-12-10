package dev.jdkman.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

class VendorConfigStoreTest {

    @TempDir
    Path tmp;

    @Test
    void writesDefaultsOnFirstRun() throws Exception {
        Paths paths = new Paths(tmp.resolve("home"));
        VendorConfigStore store = new VendorConfigStore(
                paths, new JsonFiles(JsonMapper.builder().build()));

        assertThat(store.file()).exists();
        assertThat(store.config().vendors())
                .extracting(definition -> definition.distribution())
                .contains("temurin", "zulu", "corretto", "microsoft", "semeru", "graalvm");
        assertThat(store.config().defaultDistribution()).isEqualTo("temurin");
        assertThat(Files.readString(store.file())).contains("\"vendors\"");
    }

    @Test
    void readsEditedVendorList() throws Exception {
        Paths paths = new Paths(tmp.resolve("home"));
        Files.createDirectories(paths.home());
        Files.writeString(paths.vendorsFile(), """
                {
                  "default_distribution" : "zulu",
                  "vendors" : [ {
                    "type" : "zulu",
                    "distribution" : "zulu",
                    "display_name" : "Azul Zulu",
                    "aliases" : [ "zulu", "azul" ]
                  } ]
                }
                """);
        JsonFiles json = new JsonFiles(JsonMapper.builder().build());

        VendorConfigStore store = new VendorConfigStore(paths, json);

        assertThat(store.config().defaultDistribution()).isEqualTo("zulu");
        assertThat(store.config().vendors()).singleElement()
                .satisfies(definition -> {
                    assertThat(definition.type()).isEqualTo("zulu");
                    assertThat(definition.distribution()).isEqualTo("zulu");
                    assertThat(definition.aliases()).containsExactly("zulu", "azul");
                });
        assertThat(store.fingerprint()).isNotBlank();
    }

    @Test
    void fallsBackToDefaultsForBrokenFileWithoutOverwritingIt() throws Exception {
        Paths paths = new Paths(tmp.resolve("home"));
        Files.createDirectories(paths.home());
        Files.writeString(paths.vendorsFile(), "{oops");
        JsonFiles json = new JsonFiles(JsonMapper.builder().build());

        VendorConfigStore store = new VendorConfigStore(paths, json);

        assertThat(store.config().vendors()).hasSize(10);
        assertThat(Files.readString(paths.vendorsFile())).isEqualTo("{oops");
    }

    @Test
    void fingerprintChangesWithVendorList() throws Exception {
        Paths firstHome = new Paths(tmp.resolve("first"));
        Paths secondHome = new Paths(tmp.resolve("second"));
        JsonFiles json = new JsonFiles(JsonMapper.builder().build());
        VendorConfigStore first = new VendorConfigStore(firstHome, json);

        Files.createDirectories(secondHome.home());
        Files.writeString(secondHome.vendorsFile(), """
                {"vendors":[]}
                """);
        VendorConfigStore second = new VendorConfigStore(secondHome, json);

        assertThat(first.fingerprint()).isNotEqualTo(second.fingerprint());
    }
}
