package dev.jdkman.fetch;

import java.util.Locale;

/** Expected checksum, optionally with an explicit algorithm. */
public record ChecksumSpec(String algorithm, String value) {

    public ChecksumSpec {
        algorithm = Checksum.normalize(algorithm);
        value = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);

        if (!value.isEmpty() && algorithm.isEmpty()) {
            algorithm = Checksum.inferAlgorithm(value);
        }
        if (!algorithm.isEmpty() && Checksum.digestLength(algorithm) == 0) {
            throw new IllegalArgumentException("unsupported checksum algorithm: " + algorithm);
        }
        if (!value.isEmpty()) {
            if (!Checksum.isHex(value)) {
                throw new IllegalArgumentException("checksum is not hexadecimal");
            }
            if (value.length() != Checksum.digestLength(algorithm)) {
                throw new IllegalArgumentException(
                        "checksum length " + value.length() + " does not match " + algorithm);
            }
        }
    }

    public static ChecksumSpec none() {
        return new ChecksumSpec("", "");
    }

    public boolean present() {
        return !value.isEmpty();
    }
}
