package dev.jdkman.fetch;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/** Digest helpers shared by the downloader and installers. */
public final class Checksum {

    private Checksum() {
    }

    public static MessageDigest newDigest(String algorithm) {
        try {
            return MessageDigest.getInstance(javaName(algorithm));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("unsupported checksum algorithm: " + algorithm, e);
        }
    }

    public static String hash(Path file, String algorithm) throws IOException {
        MessageDigest digest = newDigest(algorithm);
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static String hash(byte[] data, String algorithm) {
        MessageDigest digest = newDigest(algorithm);
        return HexFormat.of().formatHex(digest.digest(data));
    }

    /** Empty string when the digest length is not one of the supported ones. */
    public static String inferAlgorithm(String digest) {
        if (digest == null) {
            return "";
        }
        return switch (digest.trim().length()) {
            case 32 -> "md5";
            case 40 -> "sha1";
            case 64 -> "sha256";
            case 128 -> "sha512";
            default -> "";
        };
    }

    public static String algorithmForUrl(String url) {
        String value = url == null ? "" : url.toLowerCase(Locale.ROOT);
        if (value.endsWith(".sha512")) {
            return "sha512";
        }
        if (value.endsWith(".sha256")) {
            return "sha256";
        }
        if (value.endsWith(".sha1")) {
            return "sha1";
        }
        if (value.endsWith(".md5")) {
            return "md5";
        }
        return "";
    }

    public static int digestLength(String algorithm) {
        return switch (normalize(algorithm)) {
            case "md5" -> 32;
            case "sha1" -> 40;
            case "sha256" -> 64;
            case "sha512" -> 128;
            default -> 0;
        };
    }

    public static boolean isHex(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (!((ch >= '0' && ch <= '9')
                    || (ch >= 'a' && ch <= 'f')
                    || (ch >= 'A' && ch <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    public static String normalize(String algorithm) {
        String value = algorithm == null ? "" : algorithm.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "sha-1" -> "sha1";
            case "sha-256" -> "sha256";
            case "sha-512" -> "sha512";
            default -> value;
        };
    }

    private static String javaName(String algorithm) {
        return switch (normalize(algorithm)) {
            case "md5" -> "MD5";
            case "sha1" -> "SHA-1";
            case "sha256" -> "SHA-256";
            case "sha512" -> "SHA-512";
            default -> throw new IllegalArgumentException("unsupported checksum algorithm: " + algorithm);
        };
    }
}
