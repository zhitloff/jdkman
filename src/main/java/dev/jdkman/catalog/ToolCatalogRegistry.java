package dev.jdkman.catalog;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import dev.jdkman.domain.ToolRegistry;

/** Maps a tool id to its release catalog. */
public final class ToolCatalogRegistry {

    private final Map<String, ToolCatalog> catalogs;

    public ToolCatalogRegistry(MavenToolCatalog maven, GradleToolCatalog gradle) {
        this((ToolCatalog) maven, (ToolCatalog) gradle);
    }

    public ToolCatalogRegistry(ToolCatalog maven, ToolCatalog gradle) {
        this.catalogs = Map.of(
                ToolRegistry.MAVEN, maven,
                ToolRegistry.GRADLE, gradle);
    }

    public List<ToolVersion> catalog(String toolId) throws IOException {
        return catalogFor(toolId).catalog();
    }

    public Optional<ToolVersion> resolve(String toolId, String spec) throws IOException {
        return ToolVersions.resolve(catalog(toolId), spec);
    }

    public ToolCatalog catalogFor(String toolId) {
        String key = toolId == null ? "" : toolId.trim().toLowerCase(Locale.ROOT);
        ToolCatalog catalog = catalogs.get(key);
        if (catalog == null) {
            throw new IllegalArgumentException("unknown build tool: " + toolId);
        }
        return catalog;
    }
}
