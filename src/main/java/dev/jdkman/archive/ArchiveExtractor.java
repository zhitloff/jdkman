package dev.jdkman.archive;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

/**
 * Extracts JDK and build-tool archives into a temporary directory. Entry
 * names are checked before anything is written: absolute paths, {@code ..}
 * traversal, escaping symlinks and excessive expansion are rejected.
 */
public final class ArchiveExtractor {

    public static final long DEFAULT_MAX_TOTAL_BYTES = 4L * 1024 * 1024 * 1024;
    public static final int DEFAULT_MAX_ENTRIES = 500_000;
    public static final int DEFAULT_MAX_COMPRESSION_RATIO = 1_000;

    private static final Pattern WINDOWS_ABSOLUTE = Pattern.compile("^[A-Za-z]:.*");
    private static final int BUFFER_SIZE = 64 * 1024;

    private final long maxTotalBytes;
    private final int maxEntries;
    private final int maxCompressionRatio;

    public ArchiveExtractor() {
        this(DEFAULT_MAX_TOTAL_BYTES, DEFAULT_MAX_ENTRIES, DEFAULT_MAX_COMPRESSION_RATIO);
    }

    public ArchiveExtractor(long maxTotalBytes, int maxEntries) {
        this(maxTotalBytes, maxEntries, DEFAULT_MAX_COMPRESSION_RATIO);
    }

    public ArchiveExtractor(long maxTotalBytes, int maxEntries, int maxCompressionRatio) {
        if (maxTotalBytes <= 0 || maxEntries <= 0 || maxCompressionRatio <= 0) {
            throw new IllegalArgumentException("archive limits must be positive");
        }
        this.maxTotalBytes = maxTotalBytes;
        this.maxEntries = maxEntries;
        this.maxCompressionRatio = maxCompressionRatio;
    }

    public void extract(Path archive, Path destination) throws IOException {
        Objects.requireNonNull(archive, "archive");
        Objects.requireNonNull(destination, "destination");
        if (!Files.isRegularFile(archive)) {
            throw new ArchiveException("archive does not exist: " + archive);
        }

        Path root = destination.toAbsolutePath().normalize();
        Files.createDirectories(root);

        switch (detectFormat(archive)) {
            case ZIP -> extractZip(archive, root);
            case TAR_GZ -> extractTarGz(archive, root);
        }
    }

    private void extractZip(Path archive, Path root) throws IOException {
        int entries = 0;
        long totalBytes = 0;

        try (ZipFile zip = ZipFile.builder().setPath(archive).get()) {
            Enumeration<ZipArchiveEntry> iterator = zip.getEntries();
            while (iterator.hasMoreElements()) {
                ZipArchiveEntry entry = iterator.nextElement();
                if (++entries > maxEntries) {
                    throw new ArchiveException("archive contains more than " + maxEntries + " entries");
                }

                Path target = resolveEntry(root, entry.getName());
                if (target == null) {
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    applyMode(target, 0755);
                    continue;
                }
                if (entry.isUnixSymlink()) {
                    // Vendors do not ship symlinks in Windows JDK zips; skip defensively.
                    continue;
                }

                long size = entry.getSize();
                long compressed = entry.getCompressedSize();
                checkExpansion(size, compressed);
                if (size > 0 && totalBytes + size > maxTotalBytes) {
                    throw new ArchiveException("archive expands beyond " + maxTotalBytes + " bytes");
                }

                Files.createDirectories(target.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    totalBytes += copyLimited(in, target, maxTotalBytes - totalBytes);
                }

                int mode = entry.getUnixMode() & 0777;
                if (mode == 0) {
                    mode = defaultZipMode(root, target);
                }
                applyMode(target, mode);
            }
        }
    }

    private void extractTarGz(Path archive, Path root) throws IOException {
        int entries = 0;
        long totalBytes = 0;
        long compressedSize = Files.size(archive);

        try (InputStream file = Files.newInputStream(archive);
                GzipCompressorInputStream gzip = new GzipCompressorInputStream(file);
                TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {

            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (++entries > maxEntries) {
                    throw new ArchiveException("archive contains more than " + maxEntries + " entries");
                }

                Path target = resolveEntry(root, entry.getName());
                if (target == null) {
                    continue;
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    applyMode(target, 0755);
                    continue;
                }

                if (entry.isSymbolicLink()) {
                    createSafeSymlink(root, target, entry.getLinkName());
                    continue;
                }

                if (entry.isLink()) {
                    createSafeHardLink(root, target, entry.getLinkName());
                    continue;
                }

                if (!entry.isFile()) {
                    // Devices, FIFOs and other special entries are not needed.
                    continue;
                }

                long size = entry.getSize();
                if (size > 0 && totalBytes + size > maxTotalBytes) {
                    throw new ArchiveException("archive expands beyond " + maxTotalBytes + " bytes");
                }

                Files.createDirectories(target.getParent());
                totalBytes += copyLimited(tar, target, maxTotalBytes - totalBytes);
                if (compressedSize > 0 && totalBytes > compressedSize * maxCompressionRatio) {
                    throw new ArchiveException("archive compression ratio is too high");
                }

                int mode = entry.getMode() & 0777;
                applyMode(target, mode == 0 ? 0644 : mode);
            }
        }
    }

    private void checkExpansion(long size, long compressed) throws ArchiveException {
        if (size <= 0 || compressed <= 0) {
            return;
        }
        if (size / compressed > maxCompressionRatio) {
            throw new ArchiveException("archive compression ratio is too high");
        }
    }

    private long copyLimited(InputStream in, Path target, long remaining) throws IOException {
        if (remaining < 0) {
            throw new ArchiveException("archive expands beyond " + maxTotalBytes + " bytes");
        }
        long written = 0;
        try (OutputStream out = Files.newOutputStream(
                target,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                written += read;
                if (written > remaining) {
                    throw new ArchiveException("archive expands beyond " + maxTotalBytes + " bytes");
                }
                out.write(buffer, 0, read);
            }
        }
        return written;
    }

    /** Returns null for the archive root or entries that normalize to it. */
    private static Path resolveEntry(Path root, String rawName) throws ArchiveException {
        if (rawName == null) {
            throw new ArchiveException("archive entry has no name");
        }
        String name = rawName.replace('\\', '/');
        if (name.isEmpty() || name.equals(".") || name.equals("./")) {
            return null;
        }
        if (name.startsWith("/") || WINDOWS_ABSOLUTE.matcher(name).matches()) {
            throw new ArchiveException("unsafe archive entry: " + rawName);
        }

        Path target;
        try {
            target = root.resolve(name).normalize();
        } catch (InvalidPathException e) {
            throw new ArchiveException("invalid archive entry: " + rawName, e);
        }
        if (!target.startsWith(root)) {
            throw new ArchiveException("unsafe archive entry: " + rawName);
        }
        return target.equals(root) ? null : target;
    }

    private static void createSafeSymlink(Path root, Path target, String link) throws IOException {
        if (link == null || link.isBlank() || isAbsoluteLink(link)) {
            return;
        }
        Path resolved;
        try {
            resolved = target.getParent().resolve(link.replace('\\', '/')).normalize();
        } catch (InvalidPathException e) {
            return;
        }
        if (!resolved.startsWith(root)) {
            return;
        }

        Files.createDirectories(target.getParent());
        Files.deleteIfExists(target);
        try {
            Files.createSymbolicLink(target, Path.of(link));
        } catch (UnsupportedOperationException | FileSystemException e) {
            // Windows may reject symlinks without Developer Mode; archives that
            // need them are Unix-only in practice.
        }
    }

    private static void createSafeHardLink(Path root, Path target, String link) throws IOException {
        if (link == null || link.isBlank() || isAbsoluteLink(link)) {
            return;
        }
        Path existing;
        try {
            existing = root.resolve(link.replace('\\', '/')).normalize();
        } catch (InvalidPathException e) {
            return;
        }
        if (!existing.startsWith(root) || !Files.isRegularFile(existing, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        Files.createDirectories(target.getParent());
        Files.deleteIfExists(target);
        Files.createLink(target, existing);
    }

    private static boolean isAbsoluteLink(String link) {
        String value = link.replace('\\', '/');
        return value.startsWith("/") || WINDOWS_ABSOLUTE.matcher(value).matches();
    }

    private static int defaultZipMode(Path root, Path target) {
        Path relative = root.relativize(target);
        for (Path part : relative) {
            if ("bin".equals(part.toString())) {
                return 0755;
            }
        }
        return 0644;
    }

    private static void applyMode(Path target, int mode) {
        Set<PosixFilePermission> permissions =
                PosixFilePermissions.fromString(modeString(mode));
        try {
            Files.setPosixFilePermissions(target, permissions);
        } catch (UnsupportedOperationException | IOException e) {
            // NTFS and some mounted file systems do not expose POSIX modes.
        }
    }

    private static String modeString(int mode) {
        StringBuilder value = new StringBuilder(9);
        value.append((mode & 0400) != 0 ? 'r' : '-');
        value.append((mode & 0200) != 0 ? 'w' : '-');
        value.append((mode & 0100) != 0 ? 'x' : '-');
        value.append((mode & 0040) != 0 ? 'r' : '-');
        value.append((mode & 0020) != 0 ? 'w' : '-');
        value.append((mode & 0010) != 0 ? 'x' : '-');
        value.append((mode & 0004) != 0 ? 'r' : '-');
        value.append((mode & 0002) != 0 ? 'w' : '-');
        value.append((mode & 0001) != 0 ? 'x' : '-');
        return value.toString();
    }

    private static Format detectFormat(Path archive) throws IOException {
        byte[] magic = new byte[4];
        int read;
        try (InputStream in = Files.newInputStream(archive)) {
            read = in.read(magic);
        }
        if (read >= 4) {
            if (magic[0] == 'P' && magic[1] == 'K') {
                return Format.ZIP;
            }
            if ((magic[0] & 0xff) == 0x1f && (magic[1] & 0xff) == 0x8b) {
                return Format.TAR_GZ;
            }
        }

        String name = archive.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".zip")) {
            return Format.ZIP;
        }
        if (name.endsWith(".tar.gz") || name.endsWith(".tgz")) {
            return Format.TAR_GZ;
        }
        throw new ArchiveException("unsupported archive type: " + archive.getFileName());
    }

    private enum Format {
        ZIP,
        TAR_GZ
    }
}
