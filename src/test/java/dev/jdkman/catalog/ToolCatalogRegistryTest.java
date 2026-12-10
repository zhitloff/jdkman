package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ToolCatalogRegistryTest {

    @Test
    void dispatchesByToolId() throws Exception {
        ToolCatalog maven = () -> List.of(version("3.9.11"));
        ToolCatalog gradle = () -> List.of(version("9.2.1"));
        ToolCatalogRegistry registry = new ToolCatalogRegistry(maven, gradle);

        assertThat(registry.catalog("maven"))
                .extracting(ToolVersion::version)
                .containsExactly("3.9.11");
        assertThat(registry.resolve("gradle", "9"))
                .map(ToolVersion::version)
                .contains("9.2.1");
    }

    @Test
    void rejectsUnknownTool() {
        ToolCatalogRegistry registry = new ToolCatalogRegistry(
                () -> List.of(), () -> List.of());

        assertThatThrownBy(() -> registry.catalog("ant"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ant");
    }

    private static ToolVersion version(String version) {
        return new ToolVersion(version, "stable", "https://x/" + version, null, null,
                "sha256", "file.zip", null);
    }
}
