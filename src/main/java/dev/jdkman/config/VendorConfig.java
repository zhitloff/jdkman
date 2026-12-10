package dev.jdkman.config;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.catalog.VendorDefinition;
import dev.jdkman.catalog.VendorDefinitions;

/** Content of {@code ~/.jdkman/vendors.json}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VendorConfig(
        @JsonProperty("github_api_base_url") String githubApiBaseUrl,
        @JsonProperty("default_distribution") String defaultDistribution,
        @JsonProperty("vendors") List<VendorDefinition> vendors) {

    public VendorConfig {
        githubApiBaseUrl = blankTo(githubApiBaseUrl, "https://api.github.com");
        defaultDistribution = blankTo(defaultDistribution, "temurin");
        vendors = vendors == null
                ? VendorDefinitions.defaults()
                : List.copyOf(vendors);
    }

    public static VendorConfig defaults() {
        return new VendorConfig(null, null, null);
    }

    public String fingerprint() {
        return Integer.toHexString(Objects.hash(
                githubApiBaseUrl, defaultDistribution, vendors));
    }

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
