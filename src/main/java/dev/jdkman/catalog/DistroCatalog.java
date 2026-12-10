package dev.jdkman.catalog;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

/**
 * Distribution catalog cached for 24 hours. The cache is keyed by a vendor
 * configuration fingerprint, so editing {@code vendors.json} refreshes the list.
 */
public final class DistroCatalog {

    public static final String CACHE_FILE = "distributions-v2.json";
    public static final Duration DEFAULT_TTL = Duration.ofHours(24);

    private final Paths paths;
    private final JsonFiles json;
    private final JdkCatalog source;
    private final Clock clock;
    private final Duration ttl;
    private final String fingerprint;

    public DistroCatalog(Paths paths, JsonFiles json, JdkCatalog source, Clock clock) {
        this(paths, json, source, clock, DEFAULT_TTL, "");
    }

    public DistroCatalog(
            Paths paths, JsonFiles json, JdkCatalog source, Clock clock, Duration ttl) {
        this(paths, json, source, clock, ttl, "");
    }

    public DistroCatalog(
            Paths paths, JsonFiles json, JdkCatalog source, Clock clock, String fingerprint) {
        this(paths, json, source, clock, DEFAULT_TTL, fingerprint);
    }

    public DistroCatalog(
            Paths paths,
            JsonFiles json,
            JdkCatalog source,
            Clock clock,
            Duration ttl,
            String fingerprint) {
        this.paths = paths;
        this.json = json;
        this.source = source;
        this.clock = clock;
        this.ttl = ttl;
        this.fingerprint = fingerprint == null ? "" : fingerprint;
    }

    public List<Distribution> list() throws IOException {
        return list(false);
    }

    public List<Distribution> list(boolean refresh) throws IOException {
        Path cacheFile = paths.cache().resolve(CACHE_FILE);
        Optional<Catalog> cached = readCache(cacheFile);
        boolean sameFingerprint = cached.isPresent()
                && Objects.equals(cached.get().fingerprint(), fingerprint);

        if (!refresh && sameFingerprint && isFresh(cached.get())
                && !cached.get().distributions().isEmpty()) {
            return cached.get().distributions();
        }

        try {
            List<Distribution> distributions = clean(source.distributions());
            Catalog catalog = new Catalog(clock.instant(), distributions, fingerprint);
            writeCache(cacheFile, catalog);
            return distributions;
        } catch (IOException e) {
            if (sameFingerprint && !cached.get().distributions().isEmpty()) {
                return cached.get().distributions();
            }
            throw e;
        }
    }

    public static Optional<Distribution> find(List<Distribution> distributions, String name) {
        if (distributions == null || name == null) {
            return Optional.empty();
        }
        for (Distribution distribution : distributions) {
            if (name.equals(distribution.apiParameter())) {
                return Optional.of(distribution);
            }
        }
        return Optional.empty();
    }

    public Path cacheFile() {
        return paths.cache().resolve(CACHE_FILE);
    }

    private Optional<Catalog> readCache(Path cacheFile) {
        try {
            return json.read(cacheFile, Catalog.class);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private boolean isFresh(Catalog catalog) {
        if (catalog.fetchedAt() == null) {
            return false;
        }
        Duration age = Duration.between(catalog.fetchedAt(), clock.instant());
        return !age.isNegative() && age.compareTo(ttl) < 0;
    }

    private void writeCache(Path cacheFile, Catalog catalog) {
        try {
            paths.ensure();
            json.writeAtomic(cacheFile, catalog);
        } catch (RuntimeException ignored) {
            // Cache is an optimisation; a read-only home must not break listing.
        }
    }

    private static List<Distribution> clean(List<Distribution> distributions) {
        if (distributions == null) {
            return List.of();
        }
        List<Distribution> out = new ArrayList<>(distributions.size());
        for (Distribution distribution : distributions) {
            if (distribution.apiParameter() != null && !distribution.apiParameter().isBlank()) {
                out.add(distribution);
            }
        }
        return List.copyOf(out);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Catalog(
            @JsonProperty("fetched_at") Instant fetchedAt,
            @JsonProperty("distributions") List<Distribution> distributions,
            @JsonProperty("fingerprint") String fingerprint) {

        public Catalog {
            distributions = distributions == null ? List.of() : List.copyOf(distributions);
        }

        public Catalog(Instant fetchedAt, List<Distribution> distributions) {
            this(fetchedAt, distributions, "");
        }
    }
}
