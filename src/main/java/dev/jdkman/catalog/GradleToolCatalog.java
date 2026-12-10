package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.HttpFetcher;
import tools.jackson.core.type.TypeReference;

/** Gradle services catalog. */
public final class GradleToolCatalog implements ToolCatalog {

    private static final int CATALOG_LIMIT = 16 * 1024 * 1024;
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(10);

    private final HttpFetcher http;
    private final CatalogProperties properties;
    private final Clock clock;
    private final Duration ttl;

    private CacheEntry cache;

    public GradleToolCatalog(HttpFetcher http, CatalogProperties properties, Clock clock) {
        this(http, properties, clock, DEFAULT_TTL);
    }

    public GradleToolCatalog(
            HttpFetcher http, CatalogProperties properties, Clock clock, Duration ttl) {
        this.http = http;
        this.properties = properties;
        this.clock = clock;
        this.ttl = ttl;
    }

    @Override
    public synchronized List<ToolVersion> catalog() throws IOException {
        Instant now = clock.instant();
        if (cache != null && now.isBefore(cache.expires())) {
            return cache.versions();
        }

        URI uri = URI.create(properties.gradleBaseUrl() + "/versions/all");
        List<GradleRelease> releases = http.getJson(
                uri, new TypeReference<List<GradleRelease>>() {
                }, CATALOG_LIMIT);

        List<ToolVersion> versions = new ArrayList<>();
        for (GradleRelease release : releases) {
            if (release.version() == null
                    || release.version().isBlank()
                    || Boolean.TRUE.equals(release.snapshot())
                    || Boolean.TRUE.equals(release.nightly())
                    || Boolean.TRUE.equals(release.broken())) {
                continue;
            }

            String download = release.downloadUrl();
            if (download == null || download.isBlank()) {
                download = properties.gradleBaseUrl() + "/distributions/gradle-"
                        + release.version() + "-bin.zip";
            }
            String filename = filenameFromUrl(download, "gradle-" + release.version() + "-bin.zip");
            String channel = !Boolean.TRUE.equals(release.finalRelease())
                    || CatalogSupport.notBlank(release.rcFor())
                    || CatalogSupport.notBlank(release.milestoneFor())
                    ? "pre-release"
                    : "stable";

            versions.add(new ToolVersion(
                    release.version(),
                    channel,
                    download,
                    release.checksumUrl(),
                    release.checksum(),
                    "sha256",
                    filename,
                    release.buildTime()));
        }

        List<ToolVersion> sorted = ToolVersions.sort(versions);
        cache = new CacheEntry(now.plus(ttl), sorted);
        return sorted;
    }

    private static String filenameFromUrl(String download, String fallback) {
        try {
            String path = URI.create(download).getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < path.length()) {
                    return path.substring(slash + 1);
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Fall back to the conventional name below.
        }
        return fallback;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GradleRelease(
            @JsonProperty("version") String version,
            @JsonProperty("buildTime") String buildTime,
            @JsonProperty("snapshot") Boolean snapshot,
            @JsonProperty("nightly") Boolean nightly,
            @JsonProperty("broken") Boolean broken,
            @JsonProperty("final") Boolean finalRelease,
            @JsonProperty("downloadUrl") String downloadUrl,
            @JsonProperty("checksumUrl") String checksumUrl,
            @JsonProperty("checksum") String checksum,
            @JsonProperty("rcFor") String rcFor,
            @JsonProperty("milestoneFor") String milestoneFor) {
    }

    private record CacheEntry(Instant expires, List<ToolVersion> versions) {
    }
}
