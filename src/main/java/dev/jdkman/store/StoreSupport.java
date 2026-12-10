package dev.jdkman.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** File-system guards shared by the JDK and tool stores. */
final class StoreSupport {

    private StoreSupport() {
    }

    static void requireSingleSegment(String value, String label) {
        if (value == null
                || value.isBlank()
                || value.equals(".")
                || value.equals("..")
                || value.contains("/")
                || value.contains("\\")) {
            throw new IllegalArgumentException("invalid " + label + ": " + value);
        }
    }

    static void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
