package dev.jdkman.install;

import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.stream.Stream;

import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.Checksum;
import dev.jdkman.fetch.ChecksumSpec;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.ProgressEvent;
import dev.jdkman.fetch.ProgressListener;

/** Shared archive-cache and file-system helpers for installers. */
final class InstallSupport {

    private InstallSupport() {
    }

    static void ensureArchive(
            Path archive,
            ChecksumSpec checksum,
            String downloadUrl,
            long expectedSize,
            Downloader downloader,
            CancellationToken token,
            ProgressListener listener) throws IOException {

        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        if (Files.isRegularFile(archive)) {
            if (checksum.present()) {
                try {
                    String actual = Checksum.hash(archive, checksum.algorithm());
                    if (actual.equalsIgnoreCase(checksum.value())) {
                        long size = Files.size(archive);
                        progress.onProgress(new ProgressEvent("download", size, size, "Using cached archive"));
                        return;
                    }
                } catch (IOException ignored) {
                    // Treat an unreadable cache as corrupt and re-download it.
                }
                Files.deleteIfExists(archive);
            } else {
                long size = Files.size(archive);
                progress.onProgress(new ProgressEvent("download", size, size, "Using cached archive"));
                return;
            }
        }

        if (downloadUrl == null || downloadUrl.isBlank()) {
            throw new InstallException("no download URL was published");
        }
        downloader.download(
                URI.create(downloadUrl),
                archive,
                checksum,
                expectedSize,
                token,
                progress);
    }

    static void requireUnder(Path root, Path path, String label) throws InstallException {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(normalizedRoot) || normalized.equals(normalizedRoot)) {
            throw new InstallException("invalid " + label + ": " + path);
        }
    }

    static void requireSingleSegment(String value, String label) throws InstallException {
        if (value == null
                || value.isBlank()
                || value.equals(".")
                || value.equals("..")
                || value.contains("/")
                || value.contains("\\")) {
            throw new InstallException("invalid " + label + ": " + value);
        }
    }

    static void moveIntoPlace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target);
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

    static String baseName(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            Path name = Path.of(value).getFileName();
            return name == null || name.toString().isBlank() ? fallback : name.toString();
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
