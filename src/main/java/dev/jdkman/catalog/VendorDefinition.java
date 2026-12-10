package dev.jdkman.catalog;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One editable vendor entry from {@code ~/.jdkman/vendors.json}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VendorDefinition(
        @JsonProperty("type") String type,
        @JsonProperty("distribution") String distribution,
        @JsonProperty("display_name") String displayName,
        @JsonProperty("owner") String owner,
        @JsonProperty("base_url") String baseUrl,
        @JsonProperty("aliases") List<String> aliases,
        @JsonProperty("feature_majors") List<Integer> featureMajors,
        @JsonProperty("repo") String repo,
        @JsonProperty("repo_pattern") String repoPattern,
        @JsonProperty("version_mode") String versionMode,
        @JsonProperty("tag_prefix") String tagPrefix,
        @JsonProperty("asset_version_regex") String assetVersionRegex) {

    public VendorDefinition {
        type = type == null ? "" : type.trim().toLowerCase(java.util.Locale.ROOT);
        distribution = distribution == null ? "" : distribution.trim();
        displayName = displayName == null ? "" : displayName.trim();
        owner = owner == null ? "" : owner.trim();
        baseUrl = trimTrailingSlash(baseUrl);
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        featureMajors = featureMajors == null ? List.of() : List.copyOf(featureMajors);
        repo = repo == null ? "" : repo.trim();
        repoPattern = repoPattern == null ? "" : repoPattern.trim();
        versionMode = versionMode == null || versionMode.isBlank()
                ? "tag"
                : versionMode.trim().toLowerCase(java.util.Locale.ROOT);
        tagPrefix = tagPrefix == null ? "" : tagPrefix;
        assetVersionRegex = assetVersionRegex == null ? "" : assetVersionRegex;
    }

    public boolean valid() {
        return !distribution.isEmpty()
                && (type.equals("adoptium")
                        || type.equals("zulu")
                        || type.equals("corretto")
                        || type.equals("microsoft")
                        || type.equals("github"));
    }

    public String displayNameOrDistribution() {
        return displayName.isEmpty() ? distribution : displayName;
    }

    public String officialUri() {
        if (!baseUrl.isEmpty() && !type.equals("github")) {
            return baseUrl;
        }
        if (!owner.isEmpty()) {
            return "https://github.com/" + owner;
        }
        return baseUrl;
    }

    public Distribution toDistribution() {
        return new Distribution(
                displayNameOrDistribution(),
                distribution,
                owner,
                officialUri(),
                true,
                true,
                true,
                distribution.equals("graalvm"),
                aliases);
    }

    public String idPrefix() {
        return switch (type) {
            case "adoptium" -> "adoptium:";
            case "zulu" -> "zulu:";
            case "corretto" -> "corretto:";
            case "microsoft" -> "microsoft:";
            case "github" -> "github:" + distribution + ":";
            default -> distribution + ":";
        };
    }

    public boolean perMajorRepo() {
        return repoPattern.contains("{major}");
    }

    public String repoFor(int major) {
        if (!repoPattern.isEmpty()) {
            return repoPattern.replace("{major}", String.valueOf(major));
        }
        return repo;
    }

    private static String trimTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
