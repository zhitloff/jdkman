package dev.jdkman.shell;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;

import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.catalog.ToolVersions;
import dev.jdkman.service.ManagerService;

class ToolCommandsTest {

    private final ManagerService manager = mock(ManagerService.class);
    private final ToolCommands commands = new ToolCommands(manager);

    @Test
    void availableKeepsNewestPreReleasesAboveOlderStableOnes() throws Exception {
        when(manager.toolIds()).thenReturn(List.of("maven"));
        when(manager.availableToolVersions("maven")).thenReturn(ToolVersions.sort(List.of(
                version("3.10.3"),
                version("4.0.0-rc-7"),
                version("4.0.0-beta-3"))));

        String out = commands.available("maven", 2);

        assertThat(out)
                .contains("4.0.0-rc-7")
                .contains("4.0.0-beta-3")
                .doesNotContain("3.10.3");
        assertThat(out).contains("Showing 2 of 3 versions.");
    }

    @Test
    void availableListsEveryVersionWhenTheLimitAllowsIt() throws Exception {
        when(manager.toolIds()).thenReturn(List.of("maven"));
        when(manager.availableToolVersions("maven")).thenReturn(ToolVersions.sort(List.of(
                version("3.10.3"),
                version("4.0.0-rc-7"))));

        String out = commands.available("maven", 20);

        assertThat(out).contains("4.0.0-rc-7").contains("3.10.3").doesNotContain("Showing");
    }

    private static ToolVersion version(String version) {
        return new ToolVersion(
                version,
                version.contains("-") ? "pre-release" : "stable",
                "https://example.test/" + version,
                null,
                null,
                "sha256",
                "file.zip",
                null);
    }
}
