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
import dev.jdkman.domain.VersionSpec;

/** Installed JDKs below {@code ~/.jdkman/jdks}. */
public final class JdkStore {

    public static final String META_FILE = "jdkman.json";
    public static final String LEGACY_META_FILE = "sdkver.json";

    private final Paths paths;
    private final JsonFiles json;

    public JdkStore(Paths paths, JsonFiles json) {
        this.paths = paths;
        this.json = json;
    }

    public List<InstalledJdk> list() {
        if (!Files.isDirectory(paths.jdks())) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(paths.jdks())) {
            return entries
                    .filter(Files::isDirectory)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .map(this::read)
                    .sorted(Comparator
                            .comparing((InstalledJdk jdk) -> JavaVersion.parse(jdk.javaVersion()))
                            .reversed()
                            .thenComparing(InstalledJdk::id, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot list " + paths.jdks(), e);
        }
    }

    public Optional<InstalledJdk> find(VersionSpec spec) {
        return list().stream()
                .filter(jdk -> spec.distro() == null
                        || spec.distro().isBlank()
                        || jdk.distro().equalsIgnoreCase(spec.distro()))
                .filter(jdk -> JavaVersion.parse(jdk.javaVersion()).matches(spec.version()))
                .max(Comparator.comparing(jdk -> JavaVersion.parse(jdk.javaVersion())));
    }

    public Optional<InstalledJdk> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return list().stream()
                .filter(jdk -> id.equalsIgnoreCase(jdk.id()))
                .findFirst();
    }

    public Optional<InstalledJdk> byPath(Path path) {
        if (path == null) {
            return Optional.empty();
        }
        Path wanted = path.toAbsolutePath().normalize();
        return list().stream()
                .filter(jdk -> jdk.path().toAbsolutePath().normalize().equals(wanted))
                .findFirst();
    }

    public void delete(String id) {
        Path directory = directory(id);
        try {
            StoreSupport.deleteRecursively(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot delete " + directory, e);
        }
    }

    public void writeMeta(InstalledJdk jdk) {
        Path directory = jdk.path() != null ? jdk.path() : directory(jdk.id());
        json.writeAtomic(directory.resolve(META_FILE), jdk);
    }

    public Path directory(String id) {
        StoreSupport.requireSingleSegment(id, "JDK id");
        return paths.jdks().resolve(id);
    }

    public boolean isJdkHome(Path directory) {
        if (directory == null) {
            return false;
        }
        return Files.isRegularFile(directory.resolve("bin").resolve("java"))
                || Files.isRegularFile(directory.resolve("bin").resolve("java.exe"));
    }

    private InstalledJdk read(Path directory) {
        String name = directory.getFileName().toString();
        InstalledJdk meta = json.read(directory.resolve(META_FILE), InstalledJdk.class)
                .or(() -> json.read(directory.resolve(LEGACY_META_FILE), InstalledJdk.class))
                .orElse(null);

        String id = meta != null && meta.id() != null ? meta.id() : name;
        String distro = meta != null ? meta.distro() : null;
        String version = meta != null ? meta.javaVersion() : null;
        if (distro == null || version == null) {
            IdParts inferred = splitId(id);
            if (distro == null) {
                distro = inferred.distro();
            }
            if (version == null) {
                version = inferred.version();
            }
        }

        return new InstalledJdk(
                id,
                distro,
                version,
                meta != null ? meta.checksum() : null,
                meta != null ? meta.source() : null,
                meta != null ? meta.installedAt() : null,
                directory);
    }

    /**
     * Splits "temurin-21.0.13.1+2" into "temurin" and "21.0.13.1+2". The
     * separator is the first '-' followed by a digit, which keeps EA versions
     * such as "25-ea+36" intact.
     */
    public static IdParts splitId(String id) {
        String value = id == null ? "" : id;
        for (int i = 0; i + 1 < value.length(); i++) {
            if (value.charAt(i) == '-' && Character.isDigit(value.charAt(i + 1))) {
                return new IdParts(value.substring(0, i), value.substring(i + 1));
            }
        }
        return new IdParts(value, "");
    }

    public record IdParts(String distro, String version) {
    }
}
