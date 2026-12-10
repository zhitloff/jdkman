package dev.jdkman.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PackageFiltersTest {

    @Test
    void keepsNewestBuildPerVendorAndMajor() {
        List<JdkPackage> packages = List.of(
                pkg("temurin", "21.0.1+1"),
                pkg("temurin", "21.0.9+1"),
                pkg("temurin", "17.0.2+1"),
                pkg("zulu", "21.0.5+1"));

        assertThat(PackageFilters.latestPerMajor(packages))
                .extracting(JdkPackage::javaVersion)
                .containsExactlyInAnyOrder("21.0.9+1", "17.0.2+1", "21.0.5+1");
    }

    @Test
    void sortsNewestFirst() {
        List<JdkPackage> packages = List.of(
                pkg("zulu", "17.0.9+1"),
                pkg("temurin", "21.0.1+1"),
                pkg("corretto", "21.0.2+1"));

        assertThat(PackageFilters.sort(packages))
                .extracting(JdkPackage::javaVersion)
                .containsExactly("21.0.2+1", "21.0.1+1", "17.0.9+1");
    }

    @Test
    void sortsByDistributionThenNewest() {
        List<JdkPackage> packages = List.of(
                pkg("zulu", "21.0.5+1"),
                pkg("temurin", "17.0.2+1"),
                pkg("temurin", "21.0.9+1"),
                pkg("corretto", "21.0.1+1"),
                pkg("Zulu", "17.0.9+1"));

        assertThat(PackageFilters.sortByDistribution(packages))
                .extracting(item -> item.distribution() + " " + item.javaVersion())
                .containsExactly(
                        "corretto 21.0.1+1",
                        "temurin 21.0.9+1",
                        "temurin 17.0.2+1",
                        "zulu 21.0.5+1",
                        "Zulu 17.0.9+1");
    }

    @Test
    void extractsMajor() {
        assertThat(PackageFilters.major("21.0.13.1+2")).isEqualTo(21);
        assertThat(PackageFilters.major("8.0.512+9")).isEqualTo(8);
        assertThat(PackageFilters.major("25-ea+36")).isEqualTo(25);
        assertThat(PackageFilters.major("")).isZero();
    }

    private static JdkPackage pkg(String distribution, String javaVersion) {
        return new JdkPackage(
                "id",
                distribution,
                0,
                javaVersion,
                "ga",
                "lts",
                "jdk",
                "tar.gz",
                "linux",
                "glibc",
                "x64",
                "file.tar.gz",
                1L,
                new JdkLinks(null, null));
    }
}
