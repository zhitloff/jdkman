package dev.jdkman.fetch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChecksumTest {

    private static final String HELLO_SHA256 =
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";
    private static final String HELLO_SHA512 =
            "9b71d224bd62f3785d96d46ad3ea3d73319bfbc2890caadae2dff72519673ca7"
                    + "2323c3d99ba5c11d7c7acc6e14b8c5da0c4663475c2e5c3adef46f73bcdec043";

    @TempDir
    Path tmp;

    @Test
    void hashesBytes() {
        byte[] data = "hello".getBytes(StandardCharsets.UTF_8);

        assertThat(Checksum.hash(data, "sha256")).isEqualTo(HELLO_SHA256);
        assertThat(Checksum.hash(data, "SHA-256")).isEqualTo(HELLO_SHA256);
        assertThat(Checksum.hash(data, "sha512")).isEqualTo(HELLO_SHA512);
    }

    @Test
    void hashesFile() throws Exception {
        Path file = tmp.resolve("hello.txt");
        Files.writeString(file, "hello");

        assertThat(Checksum.hash(file, "sha256")).isEqualTo(HELLO_SHA256);
    }

    @Test
    void infersAlgorithmFromLength() {
        assertThat(Checksum.inferAlgorithm("0".repeat(32))).isEqualTo("md5");
        assertThat(Checksum.inferAlgorithm("0".repeat(40))).isEqualTo("sha1");
        assertThat(Checksum.inferAlgorithm("0".repeat(64))).isEqualTo("sha256");
        assertThat(Checksum.inferAlgorithm("0".repeat(128))).isEqualTo("sha512");
        assertThat(Checksum.inferAlgorithm("0".repeat(7))).isEmpty();
    }

    @Test
    void detectsAlgorithmFromUrl() {
        assertThat(Checksum.algorithmForUrl("https://x/file.sha512")).isEqualTo("sha512");
        assertThat(Checksum.algorithmForUrl("https://x/file.sha256")).isEqualTo("sha256");
        assertThat(Checksum.algorithmForUrl("https://x/file.sha1")).isEqualTo("sha1");
        assertThat(Checksum.algorithmForUrl("https://x/file.md5")).isEqualTo("md5");
        assertThat(Checksum.algorithmForUrl("https://x/file.zip")).isEmpty();
    }

    @Test
    void reportsDigestLengths() {
        assertThat(Checksum.digestLength("md5")).isEqualTo(32);
        assertThat(Checksum.digestLength("sha1")).isEqualTo(40);
        assertThat(Checksum.digestLength("sha256")).isEqualTo(64);
        assertThat(Checksum.digestLength("SHA-512")).isEqualTo(128);
        assertThat(Checksum.digestLength("crc32")).isZero();
    }

    @Test
    void validatesHex() {
        assertThat(Checksum.isHex("0123abcdef")).isTrue();
        assertThat(Checksum.isHex("0123ABCDEF")).isTrue();
        assertThat(Checksum.isHex("xyz")).isFalse();
        assertThat(Checksum.isHex("")).isFalse();
    }

    @Test
    void unknownAlgorithmThrows() {
        assertThatThrownBy(() -> Checksum.newDigest("crc32"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checksumSpecInfersAlgorithm() {
        ChecksumSpec spec = new ChecksumSpec("", HELLO_SHA256);

        assertThat(spec.algorithm()).isEqualTo("sha256");
        assertThat(spec.present()).isTrue();
    }

    @Test
    void checksumSpecNormalizesAlgorithmAlias() {
        assertThat(new ChecksumSpec("SHA-256", HELLO_SHA256).algorithm()).isEqualTo("sha256");
    }

    @Test
    void checksumSpecRejectsWrongLength() {
        assertThatThrownBy(() -> new ChecksumSpec("", "0".repeat(63)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checksumSpecRejectsNonHex() {
        assertThatThrownBy(() -> new ChecksumSpec("sha256", "z".repeat(64)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void noneHasNoValue() {
        ChecksumSpec spec = ChecksumSpec.none();

        assertThat(spec.present()).isFalse();
        assertThat(spec.algorithm()).isEmpty();
        assertThat(spec.value()).isEmpty();
    }
}
