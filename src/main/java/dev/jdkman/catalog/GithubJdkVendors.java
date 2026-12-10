package dev.jdkman.catalog;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.jdkman.catalog.GithubReleaseJdkCatalog.GithubVendor;

/** Vendor definitions for GitHub-hosted JDK release feeds. */
public final class GithubJdkVendors {

    private static final Pattern FIRST_VERSION =
            Pattern.compile("(\\d+(?:\\.\\d+)*(?:\\+\\d+)?)");
    private static final Pattern GRAALVM_ASSET_VERSION =
            Pattern.compile("-(\\d+\\.\\d+\\.\\d+(?:\\.\\d+)?)_");
    private static final Pattern DRAGONWELL_8 =
            Pattern.compile("jdk8u(\\d+)-ga", Pattern.CASE_INSENSITIVE);
    private static final Pattern DRAGONWELL_MAIN =
            Pattern.compile("jdk-([0-9.]+)-ga", Pattern.CASE_INSENSITIVE);

    private GithubJdkVendors() {
    }

    public static List<GithubVendor> all() {
        return List.of(
                sapMachine(),
                semeru(),
                graalvm(),
                liberica(),
                dragonwell(),
                kona());
    }

    public static GithubVendor sapMachine() {
        return new GithubVendor(
                "sap_machine",
                "SAP Machine",
                "SAP",
                List.of("sap_machine", "sapmachine", "sap"),
                major -> "SAP/SapMachine",
                List.of(),
                tag -> tag.replaceFirst("^sapmachine-", ""),
                null);
    }

    public static GithubVendor semeru() {
        return new GithubVendor(
                "semeru",
                "IBM Semeru",
                "ibmruntimes",
                List.of("semeru", "ibm"),
                major -> "ibmruntimes/semeru" + major + "-binaries",
                List.of(8, 11, 17, 21, 25),
                tag -> tag.replaceFirst("^jdk-", ""),
                null);
    }

    public static GithubVendor graalvm() {
        return new GithubVendor(
                "graalvm",
                "GraalVM Community",
                "graalvm",
                List.of("graalvm", "graalvm_community"),
                major -> "graalvm/graalvm-ce-builds",
                List.of(),
                GithubJdkVendors::firstVersion,
                GRAALVM_ASSET_VERSION);
    }

    public static GithubVendor liberica() {
        return new GithubVendor(
                "liberica",
                "BellSoft Liberica",
                "bell-sw",
                List.of("liberica", "bellsoft"),
                major -> "bell-sw/Liberica",
                List.of(),
                Function.identity(),
                null);
    }

    public static GithubVendor dragonwell() {
        return new GithubVendor(
                "dragonwell",
                "Alibaba Dragonwell",
                "dragonwell-project",
                List.of("dragonwell", "alibaba"),
                major -> "dragonwell-project/dragonwell" + major,
                List.of(8, 11, 17, 21),
                GithubJdkVendors::dragonwellVersion,
                null);
    }

    public static GithubVendor kona() {
        return new GithubVendor(
                "kona",
                "Tencent Kona",
                "Tencent",
                List.of("kona", "tencent"),
                major -> "Tencent/TencentKona-" + major,
                List.of(8, 11, 17, 21, 25),
                GithubJdkVendors::konaVersion,
                null);
    }

    static String firstVersion(String value) {
        Matcher matcher = FIRST_VERSION.matcher(value == null ? "" : value);
        return matcher.find() ? matcher.group(1) : "";
    }

    static String dragonwellVersion(String tag) {
        String value = tag == null ? "" : tag;
        Matcher eight = DRAGONWELL_8.matcher(value);
        if (eight.find()) {
            return "8.0." + eight.group(1);
        }
        Matcher main = DRAGONWELL_MAIN.matcher(value);
        if (main.find()) {
            return main.group(1);
        }
        return firstVersion(value);
    }

    static String konaVersion(String tag) {
        String value = tag == null ? "" : tag;
        value = value.replaceFirst("(?i)^TencentKona-", "");
        value = value.replaceFirst("(?i)^kona", "");
        return value.replaceFirst("(?i)-ga$", "").trim();
    }
}
