package dev.jdkman.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Friendly vendor names and their Foojay {@code api_parameter} values. */
public final class DistroAliases {

    public static final String ALL = "all";

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("temurin", "temurin"),
            Map.entry("adoptium", "temurin"),
            Map.entry("adoptopenjdk", "temurin"),
            Map.entry("zulu", "zulu"),
            Map.entry("azul", "zulu"),
            Map.entry("corretto", "corretto"),
            Map.entry("amazon", "corretto"),
            Map.entry("liberica", "liberica"),
            Map.entry("bellsoft", "liberica"),
            Map.entry("liberica_native", "liberica_native"),
            Map.entry("semeru", "semeru"),
            Map.entry("ibm", "semeru"),
            Map.entry("semeru_certified", "semeru_certified"),
            Map.entry("semeri_certified", "semeru_certified"),
            Map.entry("microsoft", "microsoft"),
            Map.entry("ms", "microsoft"),
            Map.entry("oracle", "oracle"),
            Map.entry("openjdk", "oracle_open_jdk"),
            Map.entry("oracle_open_jdk", "oracle_open_jdk"),
            Map.entry("graalvm", "graalvm"),
            Map.entry("graalvm_community", "graalvm_community"),
            Map.entry("graalvm_ce8", "graalvm_ce8"),
            Map.entry("graalvm_ce11", "graalvm_ce11"),
            Map.entry("graalvm_ce16", "graalvm_ce16"),
            Map.entry("graalvm_ce17", "graalvm_ce17"),
            Map.entry("graalvm_ce19", "graalvm_ce19"),
            Map.entry("gluon_graalvm", "gluon_graalvm"),
            Map.entry("dragonwell", "dragonwell"),
            Map.entry("alibaba", "dragonwell"),
            Map.entry("kona", "kona"),
            Map.entry("tencent", "kona"),
            Map.entry("mandrel", "mandrel"),
            Map.entry("sap_machine", "sap_machine"),
            Map.entry("sapmachine", "sap_machine"),
            Map.entry("sap", "sap_machine"),
            Map.entry("jetbrains", "jetbrains"),
            Map.entry("bisheng", "bisheng"),
            Map.entry("bi_sheng", "bisheng"),
            Map.entry("ojdk_build", "ojdk_build"),
            Map.entry("ojdkbuild", "ojdk_build"),
            Map.entry("trava", "trava"),
            Map.entry("redhat", "redhat"),
            Map.entry("red_hat", "redhat"),
            Map.entry("openlogic", "openlogic"),
            Map.entry("open_logic", "openlogic"),
            Map.entry("eliya", "eliya"),
            Map.entry("aoj", "aoj"),
            Map.entry("aoj_openj9", "aoj_openj9"));

    private static final List<String> PREFIX_NAMES = buildPrefixNames();
    private static final List<String> CANONICAL_NAMES = buildCanonicalNames();

    private DistroAliases() {
    }

    public static String normalize(String name) {
        String value = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        return ALIASES.getOrDefault(value, value);
    }

    /** Foojay "distro" filter. Empty means "any vendor". */
    public static String apiValue(String name) {
        String value = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || isAll(value)) {
            return "";
        }
        return normalize(value);
    }

    /** True for {@code all} and {@code *}: search every vendor. */
    public static boolean isAll(String name) {
        String value = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        return value.equals(ALL) || value.equals("*");
    }

    /** Alias spellings, longest first, for parsing "temurin-21.0.13". */
    public static List<String> namesByLengthDescending() {
        return PREFIX_NAMES;
    }

    /** Canonical vendor values, alphabetically sorted. */
    public static List<String> canonicalNames() {
        return CANONICAL_NAMES;
    }

    private static List<String> buildPrefixNames() {
        Set<String> names = new LinkedHashSet<>(ALIASES.keySet());
        List<String> out = new ArrayList<>(names);
        out.sort(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
        return List.copyOf(out);
    }

    private static List<String> buildCanonicalNames() {
        Set<String> names = new LinkedHashSet<>(ALIASES.values());
        List<String> out = new ArrayList<>(names);
        out.sort(Comparator.naturalOrder());
        return List.copyOf(out);
    }
}
