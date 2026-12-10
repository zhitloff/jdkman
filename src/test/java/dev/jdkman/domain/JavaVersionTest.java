package dev.jdkman.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class JavaVersionTest {

    @Test
    void parsesModernVersion() {
        JavaVersion version = JavaVersion.parse("21.0.13.1+2");

        assertThat(version.nums()).containsExactly(21, 0, 13, 1);
        assertThat(version.build()).isEqualTo(2);
        assertThat(version.ea()).isFalse();
        assertThat(version.major()).isEqualTo(21);
    }

    @Test
    void parsesEarlyAccessVersion() {
        JavaVersion version = JavaVersion.parse("25-ea+36");

        assertThat(version.nums()).containsExactly(25);
        assertThat(version.build()).isEqualTo(36);
        assertThat(version.ea()).isTrue();
    }

    @Test
    void parsesLegacyVersion() {
        JavaVersion version = JavaVersion.parse("1.8.0_402");

        assertThat(version.nums()).containsExactly(1, 8, 0);
        assertThat(version.build()).isZero();
    }

    @Test
    void stripsLeadingV() {
        assertThat(JavaVersion.parse("v21.0.1+2").nums()).containsExactly(21, 0, 1);
    }

    @Test
    void comparesNumericParts() {
        assertThat(JavaVersion.parse("21.0.2").compareTo(JavaVersion.parse("21.0.1"))).isPositive();
        assertThat(JavaVersion.parse("17").compareTo(JavaVersion.parse("21"))).isNegative();
        assertThat(JavaVersion.parse("21.0").compareTo(JavaVersion.parse("21"))).isZero();
    }

    @Test
    void gaSortsAboveEa() {
        assertThat(JavaVersion.parse("25").compareTo(JavaVersion.parse("25-ea+1"))).isPositive();
        assertThat(JavaVersion.parse("25-ea+1").compareTo(JavaVersion.parse("25"))).isNegative();
    }

    @Test
    void buildBreaksTies() {
        assertThat(JavaVersion.parse("21.0.1+2").compareTo(JavaVersion.parse("21.0.1+1"))).isPositive();
    }

    @Test
    void matchesNumericPrefix() {
        JavaVersion version = JavaVersion.parse("21.0.13.1+2");

        assertThat(version.matches("21")).isTrue();
        assertThat(version.matches("21.0")).isTrue();
        assertThat(version.matches("21.0.13.1")).isTrue();
        assertThat(version.matches("22")).isFalse();
        assertThat(version.matches("")).isTrue();
    }

    @Test
    void matchesEaSpec() {
        assertThat(JavaVersion.parse("25-ea+36").matches("25-ea")).isTrue();
        assertThat(JavaVersion.parse("25").matches("25-ea")).isFalse();
    }

    @Test
    void matchesNonNumericSpecByRawValue() {
        assertThat(JavaVersion.parse("dev").matches("dev")).isTrue();
        assertThat(JavaVersion.parse("dev").matches("other")).isFalse();
    }
}
