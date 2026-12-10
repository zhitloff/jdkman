package dev.jdkman.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.apache.commons.compress.archivers.zip.UnixStat;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import dev.jdkman.domain.Platform;

class ArchiveExtractorTest {

    private static final byte[] JAVA = "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] README = "readme\n".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tmp;

    private final ArchiveExtractor extractor = new ArchiveExtractor();

    @Test
    void extractsZipAndPreservesExecutableBit() throws Exception {
        Path archive = zip("jdk.zip", List.of(
                entry("jdk-21/", null, 0755),
                entry("jdk-21/bin/java", JAVA, 0755),
                entry("jdk-21/README", README, 0644)));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        assertThat(destination.resolve("jdk-21/bin/java")).hasContent("#!/bin/sh\n");
        assertThat(destination.resolve("jdk-21/README")).hasContent("readme\n");
        assertExecutable(destination.resolve("jdk-21/bin/java"));
    }

    @Test
    void extractsTarGzWithWrapperDirectory() throws Exception {
        Path archive = tarGz("jdk.tar.gz", List.of(
                tarDir("jdk-21/"),
                tarFile("jdk-21/bin/java", JAVA, 0755),
                tarFile("jdk-21/README", README, 0644)));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        assertThat(destination.resolve("jdk-21/bin/java")).hasContent("#!/bin/sh\n");
        assertThat(destination.resolve("jdk-21/README")).hasContent("readme\n");
        assertExecutable(destination.resolve("jdk-21/bin/java"));
    }

    @Test
    void detectsZipByMagicEvenWithUnknownExtension() throws Exception {
        Path archive = zip("jdk.bin", List.of(entry("jdk-21/README", README, 0644)));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        assertThat(destination.resolve("jdk-21/README")).hasContent("readme\n");
    }

    @Test
    void rejectsZipPathTraversal() throws Exception {
        Path archive = zip("evil.zip", List.of(entry("../evil.txt", README, 0644)));
        Path destination = tmp.resolve("out");

        assertThatThrownBy(() -> extractor.extract(archive, destination))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("unsafe");
        assertThat(tmp.resolve("evil.txt")).doesNotExist();
    }

    @Test
    void rejectsTarPathTraversal() throws Exception {
        Path archive = tarGz("evil.tar.gz", List.of(tarFile("../evil.txt", README, 0644)));
        Path destination = tmp.resolve("out");

        assertThatThrownBy(() -> extractor.extract(archive, destination))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("unsafe");
        assertThat(tmp.resolve("evil.txt")).doesNotExist();
    }

    @Test
    void rejectsAbsoluteEntry() throws Exception {
        Path archive = zip("absolute.zip", List.of(entry("/tmp/evil.txt", README, 0644)));

        assertThatThrownBy(() -> extractor.extract(archive, tmp.resolve("out")))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("unsafe");
    }

    @Test
    void skipsEscapingTarSymlink() throws Exception {
        Path archive = tarGz("link.tar.gz", List.of(
                tarFile("jdk-21/README", README, 0644),
                tarSymlink("jdk-21/link", "../../outside")));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        assertThat(destination.resolve("jdk-21/link")).doesNotExist();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void createsSafeTarSymlink() throws Exception {
        Path archive = tarGz("link.tar.gz", List.of(
                tarDir("jdk-21/"),
                tarSymlink("current", "jdk-21")));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        Path link = destination.resolve("current");
        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(Files.readSymbolicLink(link)).isEqualTo(Path.of("jdk-21"));
    }

    @Test
    void skipsZipSymlink() throws Exception {
        Path archive = zip("link.zip", List.of(entry("link", "jdk-21".getBytes(StandardCharsets.UTF_8),
                UnixStat.LINK_FLAG | 0777)));
        Path destination = tmp.resolve("out");

        extractor.extract(archive, destination);

        assertThat(Files.exists(destination.resolve("link"), LinkOption.NOFOLLOW_LINKS)).isFalse();
    }

    @Test
    void enforcesEntryLimit() throws Exception {
        Path archive = zip("many.zip", List.of(
                entry("a", README, 0644),
                entry("b", README, 0644)));
        ArchiveExtractor limited = new ArchiveExtractor(1_000_000, 1);

        assertThatThrownBy(() -> limited.extract(archive, tmp.resolve("out")))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("entries");
    }

    @Test
    void enforcesTotalSizeLimit() throws Exception {
        Path archive = zip("big.zip", List.of(entry("a", README, 0644)));
        ArchiveExtractor limited = new ArchiveExtractor(5, 100);

        assertThatThrownBy(() -> limited.extract(archive, tmp.resolve("out")))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("expands");
    }

    @Test
    void rejectsHighCompressionRatio() throws Exception {
        byte[] zeros = new byte[100_000];
        Path archive = zip("bomb.zip", List.of(entry("zeros", zeros, 0644)));
        ArchiveExtractor limited = new ArchiveExtractor(1_000_000, 100, 2);

        assertThatThrownBy(() -> limited.extract(archive, tmp.resolve("out")))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("ratio");
    }

    @Test
    void rejectsUnsupportedArchive() throws Exception {
        Path archive = tmp.resolve("jdk.rar");
        Files.writeString(archive, "not an archive");

        assertThatThrownBy(() -> extractor.extract(archive, tmp.resolve("out")))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("unsupported");
    }

    private static void assertExecutable(Path file) {
        if (!Platform.current().isWindows()) {
            assertThat(Files.isExecutable(file)).isTrue();
        }
    }

    private Path zip(String name, List<ZipEntrySpec> entries) throws IOException {
        Path file = tmp.resolve(name);
        try (ZipArchiveOutputStream zip = new ZipArchiveOutputStream(file)) {
            for (ZipEntrySpec spec : entries) {
                ZipArchiveEntry entry = new ZipArchiveEntry(spec.name());
                entry.setUnixMode(spec.mode());
                zip.putArchiveEntry(entry);
                if (spec.data() != null) {
                    zip.write(spec.data());
                }
                zip.closeArchiveEntry();
            }
        }
        return file;
    }

    private Path tarGz(String name, List<TarEntrySpec> entries) throws IOException {
        Path file = tmp.resolve(name);
        try (OutputStream out = Files.newOutputStream(file);
                GzipCompressorOutputStream gzip = new GzipCompressorOutputStream(out);
                TarArchiveOutputStream tar = new TarArchiveOutputStream(gzip)) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            for (TarEntrySpec spec : entries) {
                TarArchiveEntry entry = spec.toEntry();
                tar.putArchiveEntry(entry);
                if (spec.data() != null && spec.data().length > 0) {
                    tar.write(spec.data());
                }
                tar.closeArchiveEntry();
            }
        }
        return file;
    }

    private static ZipEntrySpec entry(String name, byte[] data, int mode) {
        return new ZipEntrySpec(name, data, mode);
    }

    private static TarEntrySpec tarFile(String name, byte[] data, int mode) {
        return new TarEntrySpec(name, data, mode, TarConstants.LF_NORMAL, null);
    }

    private static TarEntrySpec tarDir(String name) {
        return new TarEntrySpec(name, new byte[0], 0755, TarConstants.LF_DIR, null);
    }

    private static TarEntrySpec tarSymlink(String name, String target) {
        return new TarEntrySpec(name, new byte[0], 0777, TarConstants.LF_SYMLINK, target);
    }

    private record ZipEntrySpec(String name, byte[] data, int mode) {
    }

    private record TarEntrySpec(String name, byte[] data, int mode, byte type, String link) {

        TarArchiveEntry toEntry() {
            TarArchiveEntry entry = new TarArchiveEntry(name, type);
            entry.setMode(mode);
            entry.setSize(data == null ? 0 : data.length);
            if (link != null) {
                entry.setLinkName(link);
            }
            return entry;
        }
    }
}
