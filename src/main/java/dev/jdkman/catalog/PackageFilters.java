package dev.jdkman.catalog;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.jdkman.domain.JavaVersion;

/** Client-side ordering and "latest per major" helpers for Foojay results. */
public final class PackageFilters {

    private PackageFilters() {
    }

    /** Newest build per distribution and major version. */
    public static List<JdkPackage> latestPerMajor(Collection<JdkPackage> packages) {
        Map<String, JdkPackage> best = new LinkedHashMap<>();
        for (JdkPackage item : packages) {
            String key = lower(item.distribution()) + "/" + JavaVersion.parse(item.javaVersion()).major();
            JdkPackage current = best.get(key);
            if (current == null
                    || JavaVersion.parse(item.javaVersion())
                            .compareTo(JavaVersion.parse(current.javaVersion())) > 0) {
                best.put(key, item);
            }
        }
        return List.copyOf(best.values());
    }

    /** Newest first, distribution name as a tie-breaker. */
    public static List<JdkPackage> sort(Collection<JdkPackage> packages) {
        return packages.stream()
                .sorted(Comparator
                        .comparing((JdkPackage item) -> JavaVersion.parse(item.javaVersion()))
                        .reversed()
                        .thenComparing(item -> lower(item.distribution()))
                        .thenComparing(item -> String.valueOf(item.javaVersion())))
                .toList();
    }

    /** Vendor index: alphabetically by distribution, newest first inside it. */
    public static List<JdkPackage> sortByDistribution(Collection<JdkPackage> packages) {
        return packages.stream()
                .sorted(Comparator
                        .comparing((JdkPackage item) -> lower(item.distribution()))
                        .thenComparing(
                                item -> JavaVersion.parse(item.javaVersion()),
                                Comparator.reverseOrder())
                        .thenComparing(item -> String.valueOf(item.javaVersion())))
                .toList();
    }

    public static int major(String javaVersion) {
        return JavaVersion.parse(javaVersion).major();
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
