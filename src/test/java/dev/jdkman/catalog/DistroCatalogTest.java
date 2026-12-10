package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

class DistroCatalogTest {

    @TempDir
    Path tmp;

    private Paths paths;
    private JsonFiles json;
    private FakeCatalog source;
    private Clock clock;
    private DistroCatalog catalog;

    @BeforeEach
    void setUp() {
        paths = new Paths(tmp.resolve("home"));
        json = new JsonFiles(JsonMapper.builder().build());
        source = new FakeCatalog();
        clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        catalog = new DistroCatalog(paths, json, source, clock, Duration.ofHours(24));
    }

    @Test
    void cachesAndReusesFreshCatalog() throws Exception {
        source.distributions = List.of(distro("Temurin", "temurin"));

        assertThat(catalog.list()).hasSize(1);
        assertThat(catalog.list()).hasSize(1);
        assertThat(source.calls).isEqualTo(1);
        assertThat(catalog.cacheFile()).exists();

        catalog.list(true);
        assertThat(source.calls).isEqualTo(2);
    }

    @Test
    void dropsDistributionsWithoutApiParameter() throws Exception {
        source.distributions = List.of(
                distro("Temurin", "temurin"),
                distro("Old", ""));

        assertThat(catalog.list())
                .extracting(Distribution::apiParameter)
                .containsExactly("temurin");
    }

    @Test
    void fallsBackToStaleCacheWhenNetworkFails() throws Exception {
        paths.ensure();
        json.writeAtomic(catalog.cacheFile(), new DistroCatalog.Catalog(
                clock.instant().minus(Duration.ofHours(48)),
                List.of(distro("Cached", "cached"))));
        source.fail = true;

        assertThat(catalog.list())
                .extracting(Distribution::apiParameter)
                .containsExactly("cached");
    }

    @Test
    void ignoresBrokenCacheFile() throws Exception {
        paths.ensure();
        Files.writeString(catalog.cacheFile(), "{oops");
        source.distributions = List.of(distro("Temurin", "temurin"));

        assertThat(catalog.list()).hasSize(1);
        assertThat(source.calls).isEqualTo(1);
    }

    @Test
    void findsDistributionByApiParameter() {
        List<Distribution> distributions = List.of(distro("Azul Zulu", "zulu"));

        assertThat(DistroCatalog.find(distributions, "zulu"))
                .map(Distribution::name)
                .contains("Azul Zulu");
        assertThat(DistroCatalog.find(distributions, "temurin")).isEmpty();
    }

    private static Distribution distro(String name, String apiParameter) {
        return new Distribution(
                name,
                apiParameter,
                "vendor",
                null,
                true,
                true,
                true,
                false,
                List.of());
    }

    private static final class FakeCatalog implements JdkCatalog {
        int calls;
        boolean fail;
        List<Distribution> distributions = List.of();

        @Override
        public List<JdkPackage> search(SearchOptions options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public JdkDetail detail(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Distribution> distributions() throws IOException {
            calls++;
            if (fail) {
                throw new IOException("network down");
            }
            return distributions;
        }
    }
}
