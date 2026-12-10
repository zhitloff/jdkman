package dev.jdkman.catalog;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Serves a GitHub-backed vendor from its release feed and falls back to Foojay
 * when the feed is unreachable (network errors, GitHub rate limits) or returns
 * no build for the request. Foojay indexes the same official builds, so the
 * fallback does not change which vendor a package belongs to.
 */
public final class FoojayFallbackJdkCatalog implements JdkCatalog {

    private static final Logger LOG = LoggerFactory.getLogger(FoojayFallbackJdkCatalog.class);

    private final JdkCatalog primary;
    private final JdkCatalog foojay;
    private final String distribution;

    public FoojayFallbackJdkCatalog(JdkCatalog primary, JdkCatalog foojay, String distribution) {
        this.primary = Objects.requireNonNull(primary, "primary");
        this.foojay = Objects.requireNonNull(foojay, "foojay");
        this.distribution = distribution == null || distribution.isBlank()
                ? "vendor"
                : distribution;
    }

    @Override
    public List<JdkPackage> search(SearchOptions options) throws IOException {
        SearchOptions filters = options == null ? SearchOptions.defaults() : options;
        List<JdkPackage> packages;
        try {
            packages = primary.search(filters);
        } catch (IOException e) {
            LOG.warn("{}: GitHub release feed unavailable ({}), using Foojay",
                    distribution, e.getMessage());
            try {
                return foojay.search(filters);
            } catch (IOException fallbackError) {
                fallbackError.addSuppressed(e);
                throw fallbackError;
            }
        }
        if (!packages.isEmpty()) {
            return packages;
        }
        LOG.debug("{}: no build in the GitHub release feed, using Foojay", distribution);
        return foojay.search(filters);
    }

    @Override
    public JdkDetail detail(String id) throws IOException {
        if (id != null && id.startsWith("github:")) {
            return primary.detail(id);
        }
        // Packages served by Foojay carry Foojay ids, which only Foojay knows.
        return foojay.detail(id);
    }

    @Override
    public List<Distribution> distributions() throws IOException {
        return primary.distributions();
    }

    @Override
    public void invalidate() {
        primary.invalidate();
        foojay.invalidate();
    }
}
