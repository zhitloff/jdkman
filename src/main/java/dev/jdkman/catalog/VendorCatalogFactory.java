package dev.jdkman.catalog;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.jdkman.fetch.HttpFetcher;

/** Builds a concrete {@link JdkCatalog} from an editable vendor definition. */
public final class VendorCatalogFactory {

    private static final Logger LOG = LoggerFactory.getLogger(VendorCatalogFactory.class);

    private VendorCatalogFactory() {
    }

    public static JdkCatalog create(
            VendorDefinition definition,
            HttpFetcher adoptiumHttp,
            HttpFetcher vendorHttp,
            HttpFetcher aliasHttp,
            HttpFetcher githubHttp,
            String githubApiBaseUrl) {
        return switch (definition.type()) {
            case "adoptium" -> new AdoptiumJdkCatalog(
                    adoptiumHttp, base(definition, "https://api.adoptium.net"));
            case "zulu" -> new ZuluJdkCatalog(
                    vendorHttp, base(definition, "https://api.azul.com/metadata/v1"));
            case "corretto" -> new CorrettoJdkCatalog(
                    aliasHttp,
                    base(definition, "https://corretto.aws"),
                    definition.featureMajors());
            case "microsoft" -> new MicrosoftJdkCatalog(
                    aliasHttp,
                    base(definition, "https://aka.ms"),
                    definition.featureMajors());
            case "github" -> github(definition, githubHttp, githubApiBaseUrl);
            default -> throw new IllegalArgumentException(
                    "unknown vendor type: " + definition.type());
        };
    }

    private static JdkCatalog github(
            VendorDefinition definition, HttpFetcher http, String apiBaseUrl) {
        if (definition.repo().isBlank() && definition.repoPattern().isBlank()) {
            throw new IllegalArgumentException(
                    "GitHub vendor " + definition.distribution() + " has no repo");
        }
        List<Integer> features = definition.perMajorRepo()
                ? definition.featureMajors()
                : List.of();
        GithubReleaseJdkCatalog.GithubVendor vendor =
                new GithubReleaseJdkCatalog.GithubVendor(
                        definition.distribution(),
                        definition.displayNameOrDistribution(),
                        definition.owner(),
                        definition.aliases(),
                        major -> definition.repoFor(major),
                        features,
                        tagVersion(definition),
                        compile(definition.assetVersionRegex()));
        return new GithubReleaseJdkCatalog(http, apiBaseUrl, vendor);
    }

    private static Function<String, String> tagVersion(VendorDefinition definition) {
        Function<String, String> base = switch (definition.versionMode()) {
            case "first" -> GithubJdkVendors::firstVersion;
            case "dragonwell" -> GithubJdkVendors::dragonwellVersion;
            case "kona" -> GithubJdkVendors::konaVersion;
            default -> tag -> tag;
        };
        String prefix = definition.tagPrefix();
        if (prefix.isBlank()) {
            return base;
        }
        return tag -> base.apply(
                tag == null ? "" : tag.replaceFirst("^" + Pattern.quote(prefix), ""));
    }

    private static Pattern compile(String regex) {
        if (regex == null || regex.isBlank()) {
            return null;
        }
        try {
            return Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            LOG.warn("Invalid asset_version_regex '{}': {}", regex, e.getMessage());
            return null;
        }
    }

    private static String base(VendorDefinition definition, String fallback) {
        return definition.baseUrl().isBlank() ? fallback : definition.baseUrl();
    }
}
