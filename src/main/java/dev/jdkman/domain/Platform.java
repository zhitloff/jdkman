package dev.jdkman.domain;

import java.nio.file.Path;
import java.util.Locale;

/** OS / architecture values expected by Foojay and the installers. */
public record Platform(String os, String arch, String archive) {

    public static Platform current() {
        return detect(System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    public static Platform detect(String osName, String archName) {
        String os = normalizeOs(osName);
        String arch = normalizeArch(archName);
        String archive = os.equals("windows") ? "zip" : "tar.gz";
        return new Platform(os, arch, archive);
    }

    public boolean isWindows() {
        return "windows".equals(os);
    }

    public String javaExecutable() {
        return isWindows() ? "java.exe" : "java";
    }

    public Path javaBinary() {
        return Path.of("bin", javaExecutable());
    }

    private static String normalizeOs(String value) {
        String text = value == null ? "" : value.toLowerCase(Locale.ROOT);
        if (text.contains("win")) {
            return "windows";
        }
        if (text.contains("mac") || text.contains("darwin")) {
            return "macos";
        }
        if (text.contains("linux")) {
            return "linux";
        }
        return "windows";
    }

    private static String normalizeArch(String value) {
        String text = value == null ? "" : value.toLowerCase(Locale.ROOT);
        return switch (text) {
            case "amd64", "x86_64", "x64" -> "x64";
            case "aarch64", "arm64" -> "aarch64";
            case "x86", "i386", "i686" -> "x86";
            default -> text;
        };
    }
}
