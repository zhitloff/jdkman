package dev.jdkman.env;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

/** Persistent default JDK: a stable "current" link plus user env on Windows. */
public final class GlobalEnv {

    private final Paths paths;
    private final JsonFiles json;
    private final LinkManager links;
    private final EnvStore env;
    private final PathList pathList;

    public GlobalEnv(Paths paths, JsonFiles json, LinkManager links, EnvStore env, PathList pathList) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.json = Objects.requireNonNull(json, "json");
        this.links = Objects.requireNonNull(links, "links");
        this.env = Objects.requireNonNull(env, "env");
        this.pathList = Objects.requireNonNull(pathList, "pathList");
    }

    public Status enable(InstalledJdk jdk) throws IOException {
        Objects.requireNonNull(jdk, "jdk");
        paths.ensure();

        Path home = paths.currentHome();
        links.ensure(home, jdk.path());

        State old = load();
        String savedJavaHome = old.savedJavaHome();
        boolean savedPresent = old.savedJavaHomePresent();
        int savedKind = old.savedJavaHomeKind();

        if (!old.enabled() && env.persistent()) {
            EnvValue javaHome = env.read("JAVA_HOME");
            if (javaHome.present() && !pathList.samePath(javaHome.value(), home.toString())) {
                savedJavaHome = javaHome.value();
                savedPresent = true;
                savedKind = javaHome.kind();
            } else {
                savedJavaHome = null;
                savedPresent = false;
                savedKind = 0;
            }
        }

        String entry = home.resolve("bin").toString();
        State state = new State(
                true,
                jdk.id(),
                home.toString(),
                entry,
                savedJavaHome,
                savedPresent,
                savedKind);
        save(state);

        if (env.persistent()) {
            env.write("JAVA_HOME", home.toString(), EnvValue.KIND_SZ);
            EnvValue path = env.read("Path");
            int kind = path.kind() == 0 ? EnvValue.KIND_EXPAND_SZ : path.kind();
            String updated = pathList.withEntry(path.value(), entry);
            if (!updated.equals(path.value())) {
                env.write("Path", updated, kind);
            }
        }
        return inspect();
    }

    public Status disable() throws IOException {
        State state = load();
        Path home = paths.currentHome();
        String entry = home.resolve("bin").toString();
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

            try {
                EnvValue javaHome = env.read("JAVA_HOME");
                if (javaHome.present() && pathList.samePath(javaHome.value(), home.toString())) {
                    if (state.savedJavaHomePresent()) {
                        int kind = state.savedJavaHomeKind() == 0
                                ? EnvValue.KIND_SZ
                                : state.savedJavaHomeKind();
                        env.write("JAVA_HOME", state.savedJavaHome(), kind);
                    } else {
                        env.delete("JAVA_HOME");
                    }
                }
            } catch (IOException e) {
                errors.add(e);
            }
        }

        try {
            Files.deleteIfExists(paths.globalFile());
        } catch (IOException e) {
            errors.add(e);
        }

        throwIfErrors(errors);
        return inspect();
    }

    public Status inspect() throws IOException {
        State state = load();
        Path home = paths.currentHome();
        String entry = home.resolve("bin").toString();
        Optional<Path> target = links.target(home);
        boolean linkExists = links.isLink(home) || target.isPresent();

        EnvValue javaHome = env.read("JAVA_HOME");
        EnvValue path = env.read(env.persistent() ? "Path" : "PATH");
        boolean pathHasEntry = pathList.hasEntry(path.value(), entry)
                || (!env.persistent() && state.enabled());

        String jdkId = state.jdkId();
        if ((jdkId == null || jdkId.isBlank()) && target.isPresent()) {
            jdkId = target.get().getFileName().toString();
        }
        boolean enabled = state.enabled() || linkExists;

        return new Status(
                enabled,
                jdkId,
                state,
                javaHome.value(),
                javaHome.present(),
                entry,
                pathHasEntry,
                home.toString(),
                target.map(Path::toString).orElse(""),
                linkExists);
    }

    public State load() {
        return json.read(paths.globalFile(), State.class).orElseGet(State::empty);
    }

    public void save(State state) {
        paths.ensure();
        json.writeAtomic(paths.globalFile(), state);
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
    public record State(
            @JsonProperty("enabled") boolean enabled,
            @JsonProperty("jdk_id") String jdkId,
            @JsonProperty("java_home") String javaHome,
            @JsonProperty("path_entry") String pathEntry,
            @JsonProperty("saved_java_home") String savedJavaHome,
            @JsonProperty("saved_java_home_present") boolean savedJavaHomePresent,
            @JsonProperty("saved_java_home_kind") int savedJavaHomeKind) {

        public static State empty() {
            return new State(false, null, null, null, null, false, 0);
        }
    }

    public record Status(
            boolean enabled,
            String jdkId,
            State state,
            String javaHome,
            boolean javaHomeSet,
            String pathEntry,
            boolean pathHasEntry,
            String currentHome,
            String linkTarget,
            boolean linkExists) {
    }
}
