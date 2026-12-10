package dev.jdkman.env;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.domain.Tool;
import dev.jdkman.domain.ToolRegistry;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

/** Persistent Maven/Gradle defaults: "current-<tool>" plus user env. */
public final class ToolEnv {

    private final Paths paths;
    private final JsonFiles json;
    private final LinkManager links;
    private final EnvStore env;
    private final PathList pathList;

    public ToolEnv(Paths paths, JsonFiles json, LinkManager links, EnvStore env, PathList pathList) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.json = Objects.requireNonNull(json, "json");
        this.links = Objects.requireNonNull(links, "links");
        this.env = Objects.requireNonNull(env, "env");
        this.pathList = Objects.requireNonNull(pathList, "pathList");
    }

    public ToolStatus enable(String toolId, String version, Path target) throws IOException {
        Tool tool = requireTool(toolId);
        paths.ensure();

        Path home = paths.currentTool(tool.id());
        links.ensure(home, target);

        ToolEnvFile file = load();
        ToolState old = file.tools().getOrDefault(tool.id(), ToolState.empty());
        Map<String, SavedEnv> saved = new LinkedHashMap<>();
        if (!old.enabled() && env.persistent()) {
            for (String name : variableNames(tool)) {
                EnvValue value = env.read(name);
                if (value.present() && !pathList.samePath(value.value(), home.toString())) {
                    saved.put(name, new SavedEnv(true, value.value(), value.kind()));
                }
            }
        } else {
            saved.putAll(old.saved());
        }

        String entry = home.resolve(tool.binDir()).toString();
        ToolState state = new ToolState(
                true,
                version,
                home.toString(),
                entry,
                saved);
        Map<String, ToolState> tools = new LinkedHashMap<>(file.tools());
        tools.put(tool.id(), state);
        save(new ToolEnvFile(tools));

        if (env.persistent()) {
            for (String name : variableNames(tool)) {
                env.write(name, home.toString(), EnvValue.KIND_SZ);
            }
            EnvValue path = env.read("Path");
            int kind = path.kind() == 0 ? EnvValue.KIND_EXPAND_SZ : path.kind();
            String updated = pathList.withEntry(path.value(), entry);
            if (!updated.equals(path.value())) {
                env.write("Path", updated, kind);
            }
        }
        return inspect(tool.id());
    }

    public ToolStatus disable(String toolId) throws IOException {
        Tool tool = requireTool(toolId);
        ToolEnvFile file = load();
        ToolState state = file.tools().getOrDefault(tool.id(), ToolState.empty());
        Path home = paths.currentTool(tool.id());
        String entry = home.resolve(tool.binDir()).toString();
        List<IOException> errors = new ArrayList<>();

        try {
            links.remove(home);
        } catch (IOException e) {
            errors.add(e);
        }

        if (env.persistent()) {
            try {
                EnvValue path = env.read("Path");
                int kind = path.kind() == 0 ? EnvValue.KIND_EXPAND_SZ : path.kind();
                String updated = pathList.withoutEntry(path.value(), entry);
                if (!updated.equals(path.value())) {
                    env.write("Path", updated, kind);
                }
            } catch (IOException e) {
                errors.add(e);
            }

            for (String name : variableNames(tool)) {
                try {
                    EnvValue value = env.read(name);
                    if (!value.present() || !pathList.samePath(value.value(), home.toString())) {
                        continue;
                    }
                    SavedEnv saved = state.saved().get(name);
                    if (saved != null && saved.present()) {
                        int kind = saved.kind() == 0 ? EnvValue.KIND_SZ : saved.kind();
                        env.write(name, saved.value(), kind);
                    } else {
                        env.delete(name);
                    }
                } catch (IOException e) {
                    errors.add(e);
                }
            }
        }

        Map<String, ToolState> tools = new LinkedHashMap<>(file.tools());
        tools.remove(tool.id());
        save(new ToolEnvFile(tools));

        throwIfErrors(errors);
        return inspect(tool.id());
    }

    public ToolStatus inspect(String toolId) throws IOException {
        Tool tool = requireTool(toolId);
        ToolEnvFile file = load();
        ToolState state = file.tools().getOrDefault(tool.id(), ToolState.empty());

        Path home = paths.currentTool(tool.id());
        String entry = home.resolve(tool.binDir()).toString();
        Optional<Path> target = links.target(home);
        boolean linkExists = links.isLink(home) || target.isPresent();

        Map<String, String> variables = new LinkedHashMap<>();
        for (String name : variableNames(tool)) {
            EnvValue value = env.read(name);
            if (value.present()) {
                variables.put(name, value.value());
            }
        }

        EnvValue path = env.read(env.persistent() ? "Path" : "PATH");
        boolean pathHasEntry = pathList.hasEntry(path.value(), entry)
                || (!env.persistent() && state.enabled());

        String version = state.version();
        if ((version == null || version.isBlank()) && target.isPresent()) {
            version = target.get().getFileName().toString();
        }
        boolean enabled = state.enabled() || linkExists;

        return new ToolStatus(
                enabled,
                version,
                home.toString(),
                entry,
                pathHasEntry,
                linkExists,
                target.map(Path::toString).orElse(""),
                Collections.unmodifiableMap(variables));
    }

    public ToolEnvFile load() {
        return json.read(paths.toolenvFile(), ToolEnvFile.class).orElseGet(ToolEnvFile::empty);
    }

    public void save(ToolEnvFile file) {
        paths.ensure();
        json.writeAtomic(paths.toolenvFile(), file);
    }

    private static Tool requireTool(String toolId) {
        return ToolRegistry.lookup(toolId)
                .orElseThrow(() -> new IllegalArgumentException("unknown build tool: " + toolId));
    }

    private static List<String> variableNames(Tool tool) {
        List<String> names = new ArrayList<>();
        names.add(tool.homeEnv());
        names.addAll(tool.extraEnv());
        return names;
    }

    private static void throwIfErrors(List<IOException> errors) throws IOException {
        if (errors.isEmpty()) {
            return;
        }
        IOException first = errors.getFirst();
        for (int i = 1; i < errors.size(); i++) {
            first.addSuppressed(errors.get(i));
        }
        throw first;
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record SavedEnv(
            @JsonProperty("present") boolean present,
            @JsonProperty("value") String value,
            @JsonProperty("kind") int kind) {
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record ToolState(
            @JsonProperty("enabled") boolean enabled,
            @JsonProperty("version") String version,
            @JsonProperty("home") String home,
            @JsonProperty("path_entry") String pathEntry,
            @JsonProperty("saved") Map<String, SavedEnv> saved) {

        public ToolState {
            saved = saved == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(saved));
        }

        public static ToolState empty() {
            return new ToolState(false, null, null, null, Map.of());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record ToolEnvFile(@JsonProperty("tools") Map<String, ToolState> tools) {

        public ToolEnvFile {
            tools = tools == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(tools));
        }

        public static ToolEnvFile empty() {
            return new ToolEnvFile(Map.of());
        }
    }

    public record ToolStatus(
            boolean enabled,
            String version,
            String home,
            String pathEntry,
            boolean pathHasEntry,
            boolean linkExists,
            String linkTarget,
            Map<String, String> variables) {
    }
}
