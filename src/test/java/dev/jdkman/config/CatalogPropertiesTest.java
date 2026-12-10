package dev.jdkman.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CatalogPropertiesTest {

    @Test
    void providesDefaults() {
        CatalogProperties properties = new CatalogProperties(null, "", "  ", null, null);

        assertThat(properties.foojayBaseUrl()).isEqualTo("https://api.foojay.io");
        assertThat(properties.mavenBaseUrl()).isEqualTo("https://repo.maven.apache.org/maven2");
        assertThat(properties.gradleBaseUrl()).isEqualTo("https://services.gradle.org");
        assertThat(properties.adoptiumBaseUrl()).isEqualTo("https://api.adoptium.net");
        assertThat(properties.jdkProvider()).isEqualTo(CatalogProperties.PROVIDER_AUTO);
    }

    @Test
    void stripsTrailingSlashes() {
        CatalogProperties properties = new CatalogProperties(
                "https://foo/", "https://bar//", "https://baz/", null, null);

        assertThat(properties.foojayBaseUrl()).isEqualTo("https://foo");
        assertThat(properties.mavenBaseUrl()).isEqualTo("https://bar");
        assertThat(properties.gradleBaseUrl()).isEqualTo("https://baz");
    }

    @Test
    void normalizesProviderNames() {
        assertThat(new CatalogProperties(null, null, null, "Adoptium", "https://a/").jdkProvider())
                .isEqualTo(CatalogProperties.PROVIDER_ADOPTIUM);
        assertThat(new CatalogProperties(null, null, null, "disco", null).jdkProvider())
                .isEqualTo(CatalogProperties.PROVIDER_FOOJAY);
        assertThat(new CatalogProperties(null, null, null, "unknown", null).jdkProvider())
                .isEqualTo(CatalogProperties.PROVIDER_AUTO);
        assertThat(new CatalogProperties(null, null, null, "adoptium", "https://a/").adoptiumBaseUrl())
                .isEqualTo("https://a");
    }
}
