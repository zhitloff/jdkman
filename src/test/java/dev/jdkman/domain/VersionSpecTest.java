package dev.jdkman.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VersionSpecTest {

    @Test
    void parsesAtSyntax() {
        VersionSpec spec = VersionSpec.parse("temurin@21");

        assertThat(spec.distro()).isEqualTo("temurin");
        assertThat(spec.version()).isEqualTo("21");
    }

    @Test
    void normalizesDistroAlias() {
        assertThat(VersionSpec.parse("adoptium@21").distro()).isEqualTo("temurin");
        assertThat(VersionSpec.parse("amazon@21").distro()).isEqualTo("corretto");
    }

    @Test
    void parsesDistroPrefixSyntax() {
        VersionSpec spec = VersionSpec.parse("temurin-21.0.13.1+2");

        assertThat(spec.distro()).isEqualTo("temurin");
        assertThat(spec.version()).isEqualTo("21.0.13.1+2");
    }

    @Test
    void parsesPlainVersion() {
        VersionSpec spec = VersionSpec.parse("21");

        assertThat(spec.distro()).isNull();
        assertThat(spec.version()).isEqualTo("21");
        assertThat(spec.hasDistro()).isFalse();
    }

    @Test
    void parsesEmptyVersionAfterDistro() {
        VersionSpec spec = VersionSpec.parse("temurin@");

        assertThat(spec.distro()).isEqualTo("temurin");
        assertThat(spec.version()).isEmpty();
    }

    @Test
    void handlesAllAndEmpty() {
        assertThat(VersionSpec.parse("all").distro()).isNull();
        assertThat(VersionSpec.parse("").version()).isEmpty();
    }

    @Test
    void apiValueMapsAllToNoFilter() {
        assertThat(DistroAliases.apiValue("all")).isEmpty();
        assertThat(DistroAliases.apiValue("*")).isEmpty();
        assertThat(DistroAliases.apiValue("")).isEmpty();
        assertThat(DistroAliases.apiValue("adoptium")).isEqualTo("temurin");
    }

    @Test
    void canonicalNamesAreSortedAndUnique() {
        assertThat(DistroAliases.canonicalNames())
                .contains("temurin", "zulu", "corretto")
                .doesNotHaveDuplicates()
                .isSorted();
    }

    @Test
    void prefixNamesAreLongestFirst() {
        assertThat(DistroAliases.namesByLengthDescending().getFirst().length())
                .isGreaterThanOrEqualTo(DistroAliases.namesByLengthDescending().getLast().length());
    }
}
