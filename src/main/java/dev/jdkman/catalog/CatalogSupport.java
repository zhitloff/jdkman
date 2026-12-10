package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import dev.jdkman.domain.DistroAliases;
import dev.jdkman.fetch.FetchException;

/** Small helpers shared by the vendor catalogs. */
final class CatalogSupport {

    static final Set<Integer> LTS_FEATURES = Set.of(8, 11, 17, 21, 25);

    private CatalogSupport() {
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
