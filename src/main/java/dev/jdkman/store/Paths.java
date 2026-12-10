package dev.jdkman.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Directory layout below {@code ~/.jdkman} or {@code JDKMAN_HOME}. */
public record Paths(Path home) {

    public Paths {
        home = Objects.requireNonNull(home, "home").toAbsolutePath().normalize();
    }

    public static Paths resolve() {
        return resolveFrom(System.getenv("JDKMAN_HOME"), System.getProperty("user.home"));
    }

    public static Paths resolveFrom(String home, String userHome) {
        String value = home == null ? "" : home.trim();
        if (value.isEmpty()) {
            String base = userHome == null || userHome.isBlank()
                    ? System.getProperty("user.home")
                    : userHome;
            value = Path.of(base, ".jdkman").toString();
        }
        return new Paths(Path.of(value));
    }

    public Path jdks() {
        return home.resolve("jdks");
    }

    public Path tools() {
        return home.resolve("tools");
    }

    public Path toolDir(String name) {
        return tools().resolve(name);
    }

    public Path downloads() {
        return home.resolve("downloads");
    }

    public Path bin() {
        return home.resolve("bin");
    }

    public Path cache() {
        return home.resolve("cache");
    }

    public Path logs() {
        return home.resolve("logs");
    }

    public Path shell() {
        return home.resolve("shell");
    }

    public Path configFile() {
        return home.resolve("config.json");
    }

    public Path vendorsFile() {
        return home.resolve("vendors.json");
    }

    public Path globalFile() {
        return home.resolve("global.json");
    }

    public Path toolenvFile() {
        return home.resolve("toolenv.json");
    }

    public Path currentHome() {
        return home.resolve("current");
    }

    public Path currentTool(String tool) {
        return home.resolve("current-" + tool);
    }

    public boolean isUnder(Path path) {
        if (path == null) {
            return false;
        }
        return path.toAbsolutePath().normalize().startsWith(home);
    }

    public void ensure() {
        for (Path directory : List.of(home, jdks(), tools(), downloads(), bin(), cache(), logs(), shell())) {
            try {
                Files.createDirectories(directory);
            } catch (IOException e) {
                throw new UncheckedIOException("cannot create " + directory, e);
            }
        }
    }
}
