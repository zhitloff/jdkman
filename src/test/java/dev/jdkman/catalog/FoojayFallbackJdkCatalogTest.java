package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.jdkman.fetch.FetchException;

class FoojayFallbackJdkCatalogTest {

    private static final SearchOptions OPTIONS = new SearchOptions(
            "sap_machine", "21", false, "aarch64", "macos", "tar.gz", null, false);

    @Test
    void usesTheGithubFeedWhenItHasBuilds() throws Exception {
        StubCatalog github = new StubCatalog(List.of(pkg("github:sap_machine:1")));
        StubCatalog foojay = new StubCatalog(List.of(pkg("foojay-id")));
        FoojayFallbackJdkCatalog catalog =
                new FoojayFallbackJdkCatalog(github, foojay, "sap_machine");

        assertThat(catalog.search(OPTIONS)).extracting(JdkPackage::id)
                .containsExactly("github:sap_machine:1");
        assertThat(foojay.searches).isEmpty();
    }

    @Test
    void fallsBackToFoojayWhenTheGithubFeedFails() throws Exception {
        StubCatalog github = new StubCatalog(new FetchException("rate limited", true));
        StubCatalog foojay = new StubCatalog(List.of(pkg("foojay-id")));
        FoojayFallbackJdkCatalog catalog =
                new FoojayFallbackJdkCatalog(github, foojay, "sap_machine");

        assertThat(catalog.search(OPTIONS)).extracting(JdkPackage::id)
                .containsExactly("foojay-id");
        assertThat(foojay.searches).containsExactly("sap_machine");
    }

    @Test
    void fallsBackToFoojayWhenTheGithubFeedHasNoBuild() throws Exception {
        StubCatalog github = new StubCatalog(List.of());
        StubCatalog foojay = new StubCatalog(List.of(pkg("foojay-id")));
        FoojayFallbackJdkCatalog catalog =
                new FoojayFallbackJdkCatalog(github, foojay, "sap_machine");

        assertThat(catalog.search(OPTIONS)).extracting(JdkPackage::id)
                .containsExactly("foojay-id");
        assertThat(foojay.searches).containsExactly("sap_machine");
    }

    @Test
    void reportsTheFoojayErrorWhenBothSourcesFail() {
        FetchException githubError = new FetchException("rate limited", true);
        FetchException foojayError = new FetchException("foojay down", true);
        StubCatalog github = new StubCatalog(githubError);
        StubCatalog foojay = new StubCatalog(foojayError);
        FoojayFallbackJdkCatalog catalog =
                new FoojayFallbackJdkCatalog(github, foojay, "sap_machine");

        Throwable thrown = catchThrowable(() -> catalog.search(OPTIONS));

        assertThat(thrown).isSameAs(foojayError);
        assertThat(thrown.getSuppressed()).containsExactly(githubError);
    }

    @Test
    void routesPackageIdsToTheCatalogThatServesThem() throws Exception {
        StubCatalog github = new StubCatalog(List.of());
        StubCatalog foojay = new StubCatalog(List.of());
        FoojayFallbackJdkCatalog catalog =
                new FoojayFallbackJdkCatalog(github, foojay, "sap_machine");

        assertThat(catalog.detail("github:sap_machine:1").filename()).isEqualTo("github");
        assertThat(catalog.detail("0d0ddc3b-4c4a-4a3a-9e7c-3f4b4a7b6f1a").filename())
                .isEqualTo("foojay");
        assertThat(github.details).containsExactly("github:sap_machine:1");
        assertThat(foojay.details).containsExactly("0d0ddc3b-4c4a-4a3a-9e7c-3f4b4a7b6f1a");
    }

    private static JdkPackage pkg(String id) {
        return new JdkPackage(
                id, "sap_machine", 21, "21.0.1", "ga", "lts", "jdk", "tar.gz",
                "macos", "libc", "aarch64", id + ".tar.gz", 1L, null);
    }

    private static final class StubCatalog implements JdkCatalog {

        private final List<JdkPackage> packages;
        private final IOException failure;
        private final List<String> searches = new ArrayList<>();
        private final List<String> details = new ArrayList<>();

        private StubCatalog(List<JdkPackage> packages) {
            this.packages = packages;
            this.failure = null;
        }

        private StubCatalog(IOException failure) {
            this.packages = List.of();
            this.failure = failure;
        }

        @Override
        public List<JdkPackage> search(SearchOptions options) throws IOException {
            searches.add(options.distro());
            if (failure != null) {
                throw failure;
            }
            return packages;
        }

        @Override
        public JdkDetail detail(String id) {
            details.add(id);
            return new JdkDetail(
                    id.startsWith("github:") ? "github" : "foojay",
                    "https://example.test/" + id, null, null, null, null);
        }

        @Override
        public List<Distribution> distributions() {
            return List.of();
        }
    }
}
