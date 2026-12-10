package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ToolVersionsTest {

    @Test
    void sortsNewestFirst() {
        List<ToolVersion> versions = List.of(
                version("3.9.10"),
                version("3.10.0"),
                version("3.9.11"));

        assertThat(ToolVersions.sort(versions))
                .extracting(ToolVersion::version)
                .containsExactly("3.10.0", "3.9.11", "3.9.10");
    }

    @Test
    void resolvesExactBeforePrefix() {
        List<ToolVersion> versions = List.of(
                version("3.9.12"),
                version("3.9.11"),
                version("3.10.0"));

        assertThat(ToolVersions.resolve(versions, "3.9.11"))
                .map(ToolVersion::version)
                .contains("3.9.11");
        assertThat(ToolVersions.resolve(versions, "3.9"))
                .map(ToolVersion::version)
                .contains("3.9.12");
        assertThat(ToolVersions.resolve(versions, "4")).isEmpty();
    }

    @Test
    void sortsPreReleasesNewestFirst() {
        List<ToolVersion> versions = List.of(
                version("3.10.3"),
                version("4.0.0-alpha-9"),
                version("4.0.0-alpha-13"),
                version("4.0.0-beta-3"),
                version("4.0.0-rc-7"),
                version("4.0.0-rc-6"));

        assertThat(ToolVersions.sort(versions))
                .extracting(ToolVersion::version)
                .containsExactly(
                        "4.0.0-rc-7",
                        "4.0.0-rc-6",
                        "4.0.0-beta-3",
                        "4.0.0-alpha-13",
                        "4.0.0-alpha-9",
                        "3.10.3");
    }

    @Test
    void finalReleaseSortsAboveItsPreReleases() {
        List<ToolVersion> versions = List.of(
                version("4.0.0-rc-7"),
                version("4.0.0"),
                version("4.0.1"));

        assertThat(ToolVersions.sort(versions))
                .extracting(ToolVersion::version)
                .containsExactly("4.0.1", "4.0.0", "4.0.0-rc-7");
    }

    @Test
    void resolvesPreReleaseSpec() {
        List<ToolVersion> versions = List.of(
                version("3.10.3"),
                version("4.0.0-rc-7"),
                version("4.0.0-rc-6"));

        assertThat(ToolVersions.resolve(versions, "4.0.0-rc-6"))
                .map(ToolVersion::version)
                .contains("4.0.0-rc-6");
        assertThat(ToolVersions.resolve(versions, "4"))
                .map(ToolVersion::version)
                .contains("4.0.0-rc-7");
    }

    private static ToolVersion version(String version) {
        return new ToolVersion(
                version,
                "stable",
                "https://example.test/" + version,
                null,
                null,
                "sha256",
                "file.zip",
                null);
    }
}
