package dev.jdkman.config;

import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Base URLs and provider selection for the upstream catalogs. */
@ConfigurationProperties(prefix = "jdkman.catalog")
public record CatalogProperties(
        String foojayBaseUrl,
        String mavenBaseUrl,
        String gradleBaseUrl,
        String jdkProvider,
        String adoptiumBaseUrl) {

    public static final String PROVIDER_AUTO = "auto";
    public static final String PROVIDER_ADOPTIUM = "adoptium";
    public static final String PROVIDER_FOOJAY = "foojay";

    public CatalogProperties {
        foojayBaseUrl = normalize(foojayBaseUrl, "https://api.foojay.io");
        mavenBaseUrl = normalize(mavenBaseUrl, "https://repo.maven.apache.org/maven2");
        gradleBaseUrl = normalize(gradleBaseUrl, "https://services.gradle.org");
        adoptiumBaseUrl = normalize(adoptiumBaseUrl, "https://api.adoptium.net");
        jdkProvider = normalizeProvider(jdkProvider);
    }

    private static String normalizeProvider(String value) {
        if (value == null || value.isBlank()) {
            return PROVIDER_AUTO;
        }
        String provider = value.trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "adoptium", "temurin", "eclipse" -> PROVIDER_ADOPTIUM;
            case "foojay", "disco" -> PROVIDER_FOOJAY;
            default -> PROVIDER_AUTO;
        };
    }

    private static String normalize(String value, String fallback) {
        String result = value == null || value.isBlank() ? fallback : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
