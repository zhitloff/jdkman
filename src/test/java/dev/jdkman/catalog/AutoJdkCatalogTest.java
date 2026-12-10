package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AutoJdkCatalogTest {

    @Test
    void temurinAndBlankQueriesGoToAdoptium() throws Exception {
        RecordingCatalog adoptium = new RecordingCatalog("adoptium");
        RecordingCatalog foojay = new RecordingCatalog("foojay");
        AutoJdkCatalog catalog = new AutoJdkCatalog(adoptium, foojay);

        catalog.search(new SearchOptions(
                "temurin", "21", false, "aarch64", "macos", "tar.gz", null, false));
        catalog.search(new SearchOptions(
                null, "", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(adoptium.searches).containsExactly("temurin", "");
        assertThat(foojay.searches).isEmpty();
    }

    @Test
    void otherDistributionsGoToFoojay() throws Exception {
        RecordingCatalog adoptium = new RecordingCatalog("adoptium");
        RecordingCatalog foojay = new RecordingCatalog("foojay");
        AutoJdkCatalog catalog = new AutoJdkCatalog(adoptium, foojay);

        catalog.search(new SearchOptions(
                "corretto", "21", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(adoptium.searches).isEmpty();
        assertThat(foojay.searches).containsExactly("corretto");
    }

    @Test
    void detailRoutesByPackageId() throws Exception {
        RecordingCatalog adoptium = new RecordingCatalog("adoptium");
        RecordingCatalog foojay = new RecordingCatalog("foojay");
        AutoJdkCatalog catalog = new AutoJdkCatalog(adoptium, foojay);

        assertThat(catalog.detail("adoptium:jdk-21.0.13.1+2:mac:aarch64:tar.gz").filename())
                .isEqualTo("adoptium.adoptium:jdk-21.0.13.1+2:mac:aarch64:tar.gz");
        assertThat(catalog.detail("foojay-id").filename()).isEqualTo("foojay.foojay-id");
        assertThat(adoptium.details).containsExactly("adoptium:jdk-21.0.13.1+2:mac:aarch64:tar.gz");
        assertThat(foojay.details).containsExactly("foojay-id");
    }

    @Test
    void missingDefaultVendorFallsBackToFirstConfigured() throws Exception {
        RecordingCatalog zulu = new RecordingCatalog("zulu");
        RecordingCatalog foojay = new RecordingCatalog("foojay");
        AutoJdkCatalog catalog = new AutoJdkCatalog(
                Map.of("zulu", zulu), Map.of("zulu:", zulu), foojay, "temurin", null);

        catalog.search(new SearchOptions(
                null, "", false, "aarch64", "macos", "tar.gz", null, false));

        assertThat(zulu.searches).containsExactly("");
        assertThat(foojay.searches).isEmpty();
    }

    @Test
    void distributionsComeFromAdoptium() throws Exception {
        RecordingCatalog adoptium = new RecordingCatalog("adoptium");
        RecordingCatalog foojay = new RecordingCatalog("foojay");
        AutoJdkCatalog catalog = new AutoJdkCatalog(adoptium, foojay);

        assertThat(catalog.distributions()).extracting(Distribution::apiParameter)
                .containsExactly("temurin");
        assertThat(adoptium.distributionsCalled).isTrue();
        assertThat(foojay.distributionsCalled).isFalse();
    }

    private static final class RecordingCatalog implements JdkCatalog {

        private final String name;
        private final List<String> searches = new ArrayList<>();
        private final List<String> details = new ArrayList<>();
        private boolean distributionsCalled;

        private RecordingCatalog(String name) {
            this.name = name;
        }

        @Override
        public List<JdkPackage> search(SearchOptions options) throws IOException {
            searches.add(options.distro() == null ? "" : options.distro());
            return List.of();
        }

        @Override
        public JdkDetail detail(String id) {
            details.add(id);
            return new JdkDetail(name + "." + id, "https://example.test/" + name, null, null, null, null);
        }

        @Override
        public List<Distribution> distributions() {
            distributionsCalled = true;
            return List.of(new Distribution(
                    "Temurin", "temurin", "eclipse_foundation", null, true, true, true, false, List.of()));
        }
    }
}
