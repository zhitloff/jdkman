package dev.jdkman.catalog;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import dev.jdkman.domain.DistroAliases;

/**
 * Routes known vendors to their direct catalogs (Adoptium, Azul, Corretto,
 * Microsoft, GitHub release feeds) and everything else to Foojay.
 */
public final class AutoJdkCatalog implements JdkCatalog {

    private final Map<String, JdkCatalog> direct;
    private final List<Map.Entry<String, JdkCatalog>> byPrefix;
    private final JdkCatalog fallback;
    private final String defaultDistribution;
    private final List<Distribution> distributions;

    public AutoJdkCatalog(JdkCatalog adoptium, JdkCatalog foojay) {
        this(
                Map.of(AdoptiumJdkCatalog.DISTRIBUTION, adoptium),
                Map.of("adoptium:", adoptium),
                foojay,
                AdoptiumJdkCatalog.DISTRIBUTION,
                null);
    }

    public AutoJdkCatalog(
            Map<String, JdkCatalog> direct,
            Map<String, JdkCatalog> byPrefix,
            JdkCatalog fallback) {
        this(direct, byPrefix, fallback, AdoptiumJdkCatalog.DISTRIBUTION, null);
    }

    public AutoJdkCatalog(
            Map<String, JdkCatalog> direct,
            Map<String, JdkCatalog> byPrefix,
            JdkCatalog fallback,
            String defaultDistribution,
            List<Distribution> distributions) {
        this.direct = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(direct, "direct")));
        this.fallback = Objects.requireNonNull(fallback, "fallback");
        this.defaultDistribution = defaultDistribution == null || defaultDistribution.isBlank()
                ? AdoptiumJdkCatalog.DISTRIBUTION
                : defaultDistribution;
        this.distributions = distributions == null ? null : List.copyOf(distributions);
        List<Map.Entry<String, JdkCatalog>> prefixes =
                new ArrayList<>(Objects.requireNonNull(byPrefix, "byPrefix").entrySet());
        prefixes.sort(Comparator.comparingInt(
                (Map.Entry<String, JdkCatalog> entry) -> entry.getKey().length()).reversed());
        this.byPrefix = List.copyOf(prefixes);
    }

    @Override
    public List<JdkPackage> search(SearchOptions options) throws IOException {
        SearchOptions filters = options == null ? SearchOptions.defaults() : options;
        String distro = DistroAliases.apiValue(filters.distro());
        if (distro.isEmpty()) {
            JdkCatalog preferred = direct.get(defaultDistribution);
            if (preferred != null) {
                return preferred.search(filters);
            }
            return direct.values().stream()
                    .findFirst()
                    .orElse(fallback)
                    .search(filters);
        }
        JdkCatalog catalog = direct.get(distro);
        return catalog == null ? fallback.search(filters) : catalog.search(filters);
    }

    @Override
    public JdkDetail detail(String id) throws IOException {
        if (id != null) {
            for (Map.Entry<String, JdkCatalog> entry : byPrefix) {
                if (id.startsWith(entry.getKey())) {
                    return entry.getValue().detail(id);
                }
            }
        }
        return fallback.detail(id);
    }

    @Override
    public List<Distribution> distributions() throws IOException {
        if (distributions != null) {
            return distributions;
        }
        Map<String, Distribution> unique = new LinkedHashMap<>();
        for (JdkCatalog catalog : direct.values()) {
            for (Distribution distribution : catalog.distributions()) {
                if (distribution.apiParameter() != null) {
                    unique.putIfAbsent(distribution.apiParameter(), distribution);
                }
            }
        }
        return List.copyOf(unique.values());
    }

    @Override
    public void invalidate() {
        direct.values().stream()
                .distinct()
                .forEach(JdkCatalog::invalidate);
    }

    static boolean isTemurin(String distro) {
        String value = DistroAliases.apiValue(distro);
        return value.isEmpty() || AdoptiumJdkCatalog.DISTRIBUTION.equals(value);
    }

    static boolean isAdoptiumId(String id) {
        return id != null && id.startsWith("adoptium:");
    }
}
