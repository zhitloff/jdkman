package dev.jdkman.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Locates the real JDK home inside an extracted archive. */
public final class JdkHomeFinder {

    private static final int MAX_DEPTH = 4;

    private JdkHomeFinder() {
    }

    public static Path find(Path root) throws IOException {
        return find(root, 0);
    }

    public static boolean isJdkHome(Path directory) {
        if (directory == null) {
            return false;
        }
        return Files.isRegularFile(directory.resolve("bin").resolve("java"))
                || Files.isRegularFile(directory.resolve("bin").resolve("java.exe"));
    }

    private static Path find(Path root, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new InstallException("could not locate java in the archive");
        }
        if (isJdkHome(root)) {
            return root;
        }

        List<Path> directories = childDirectories(root);
        if (directories.isEmpty()) {
            throw new InstallException("could not locate java in the archive");
        }
        if (directories.size() == 1) {
            return find(directories.getFirst(), depth + 1);
        }
        for (Path directory : directories) {
            if (isJdkHome(directory)) {
                return directory;
            }
        }
        throw new InstallException("could not locate java in the archive");
    }

    private static List<Path> childDirectories(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(root)) {
            return entries
                    .filter(Files::isDirectory)
                    .sorted()
                    .toList();
        }
    }
}
