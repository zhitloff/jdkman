package dev.jdkman.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import dev.jdkman.domain.JavaVersion;
import dev.jdkman.domain.Tool;
import dev.jdkman.domain.ToolRegistry;

/** Installed Maven and Gradle versions below {@code ~/.jdkman/tools}. */
public final class ToolStore {

    public static final String META_FILE = "jdkman.json";
    public static final String LEGACY_META_FILE = "sdkver.json";

    private final Paths paths;
    private final JsonFiles json;

    public ToolStore(Paths paths, JsonFiles json) {
        this.paths = paths;
        this.json = json;
    }

    public List<InstalledTool> list(String toolId) {
        Tool tool = requireTool(toolId);
        Path root = paths.toolDir(tool.id());
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(root)) {
            return entries
                    .filter(Files::isDirectory)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .map(path -> read(tool.id(), path))
                    .sorted(Comparator
                            .comparing((InstalledTool item) -> JavaVersion.parse(item.version()))
                            .reversed()
                            .thenComparing(InstalledTool::id, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot list " + root, e);
        }
    }

    /** Exact version wins; otherwise the spec is treated as a numeric prefix. */
    public Optional<InstalledTool> find(String toolId, String spec) {
        String wanted = spec == null ? "" : spec.trim();
        List<InstalledTool> installed = list(toolId);
        for (InstalledTool item : installed) {
            if (item.version().equalsIgnoreCase(wanted)) {
                return Optional.of(item);
            }
        }
        return installed.stream()
                .filter(item -> JavaVersion.parse(item.version()).matches(wanted))
                .findFirst();
    }

    public void delete(String toolId, String version) {
        Tool tool = requireTool(toolId);
        Path directory = directory(tool.id(), version);
        try {
            StoreSupport.deleteRecursively(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot delete " + directory, e);
        }
    }

    public void writeMeta(InstalledTool item) {
        Path directory = item.path() != null
                ? item.path()
                : directory(item.tool(), item.version());
        json.writeAtomic(directory.resolve(META_FILE), item);
    }

    public Path directory(String toolId, String version) {
        Tool tool = requireTool(toolId);
        StoreSupport.requireSingleSegment(version, "version");
        return paths.toolDir(tool.id()).resolve(version);
    }

    private InstalledTool read(String toolId, Path directory) {
        String name = directory.getFileName().toString();
        InstalledTool meta = json.read(directory.resolve(META_FILE), InstalledTool.class)
                .or(() -> json.read(directory.resolve(LEGACY_META_FILE), InstalledTool.class))
                .orElse(null);

        String tool = meta != null && meta.tool() != null ? meta.tool() : toolId;
        String version = meta != null && meta.version() != null ? meta.version() : name;
        String id = meta != null && meta.id() != null ? meta.id() : version;

        return new InstalledTool(
                tool,
                version,
                id,
                meta != null ? meta.source() : null,
                meta != null ? meta.checksum() : null,
                meta != null ? meta.installedAt() : null,
                directory);
    }

    private static Tool requireTool(String toolId) {
        return ToolRegistry.lookup(toolId)
                .orElseThrow(() -> new IllegalArgumentException("unknown build tool: " + toolId));
    }

}
