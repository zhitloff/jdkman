package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import dev.jdkman.domain.DistroAliases;
import dev.jdkman.fetch.FetchException;

/** Small helpers shared by the vendor catalogs. */
final class CatalogSupport {

    static final Set<Integer> LTS_FEATURES = Set.of(8, 11, 17, 21, 25);
    static final Set<String> COMMON_ARCHS = Set.of("x64", "aarch64", "x86");
    static final Set<String> MODERN_ARCHS = Set.of("x64", "aarch64");

    private CatalogSupport() {
    }

    /** Canonical OS key: {@code macos}, {@code windows} or {@code linux}. */
    static String osKey(String os) {
        return switch (os == null ? "" : os.toLowerCase(Locale.ROOT)) {
            case "macos", "mac", "darwin" -> "macos";
            case "windows" -> "windows";
            case "linux" -> "linux";
            default -> null;
        };
    }

    /** Canonical CPU architecture key or {@code null} for an unknown architecture. */
    static String archKey(String arch) {
        return switch (arch == null ? "" : arch.toLowerCase(Locale.ROOT)) {
            case "x64", "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "aarch64";
            case "x86", "i386", "i686" -> "x86";
            case "ppc64le" -> "ppc64le";
            case "s390x" -> "s390x";
            case "arm" -> "arm";
            default -> null;
        };
    }

    /** Architecture key, provided the vendor publishes builds for it. */
    static String archKey(String arch, Set<String> supported) {
        String key = archKey(arch);
        return key != null && supported.contains(key) ? key : null;
    }

    static boolean supports(String distro, String distribution) {
        String value = DistroAliases.apiValue(distro);
        return value.isEmpty() || distribution.equals(value);
    }

    static String ltsTerm(int major) {
        return LTS_FEATURES.contains(major) ? "lts" : null;
    }

    static String firstNonBlank(String first, String second) {
        return notBlank(first) ? first : second;
    }

    static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    static String normalizeBaseUrl(String value) {
        String result = Objects.requireNonNull(value, "baseUrl").trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    static String lastSegment(URI uri) {
        String path = uri == null ? "" : uri.getPath();
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    static boolean isNotFound(IOException exception) {
        return exception instanceof FetchException
                && exception.getMessage() != null
                && exception.getMessage().startsWith("HTTP 404");
    }

    static String encode(Map<String, String> values) {
        return values.entrySet().stream()
                .map(entry -> urlEncode(entry.getKey()) + "=" + urlEncode(entry.getValue()))
                .collect(Collectors.joining("&"));
    }

    static String encodePath(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
