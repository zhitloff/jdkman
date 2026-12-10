package dev.jdkman.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import dev.jdkman.domain.Tool;

/** Locates the real Maven/Gradle home inside an extracted archive. */
public final class ToolHomeFinder {

    private static final int MAX_DEPTH = 4;

    private ToolHomeFinder() {
    }

    public static Path find(Path root, Tool tool) throws IOException {
        return find(root, tool, 0);
    }

    public static boolean isHome(Path directory, Tool tool) {
        if (directory == null) {
            return false;
        }
        Path bin = directory.resolve(tool.binDir());
        if (Files.isRegularFile(bin.resolve(tool.executable()))) {
            return true;
        }
        String base = baseExecutable(tool.executable());
        return !base.equals(tool.executable()) && Files.isRegularFile(bin.resolve(base));
    }

    private static Path find(Path root, Tool tool, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new InstallException("could not locate " + tool.name() + " in the archive");
        }
        if (isHome(root, tool)) {
            return root;
        }

        List<Path> directories = childDirectories(root);
        if (directories.isEmpty()) {
            throw new InstallException("could not locate " + tool.name() + " in the archive");
        }
        if (directories.size() == 1) {
            return find(directories.getFirst(), tool, depth + 1);
        }
        for (Path directory : directories) {
            if (isHome(directory, tool)) {
                return directory;
            }
        }
        throw new InstallException("could not locate " + tool.name() + " in the archive");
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

    private static String baseExecutable(String executable) {
        if (executable.endsWith(".cmd")) {
            return executable.substring(0, executable.length() - 4);
        }
        if (executable.endsWith(".bat")) {
            return executable.substring(0, executable.length() - 4);
        }
        return executable;
    }
}
