package dev.jdkman.catalog;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import dev.jdkman.domain.JavaVersion;

/** Ordering and spec resolution shared by Maven and Gradle. */
public final class ToolVersions {

    private ToolVersions() {
    }

    public static List<ToolVersion> sort(Collection<ToolVersion> versions) {
        return versions.stream()
                .sorted(Comparator
                        .comparing((ToolVersion item) -> JavaVersion.parse(item.version()))
                        .reversed()
                        .thenComparing(item -> String.valueOf(item.version())))
                .toList();
    }

    /** Exact version wins; otherwise the spec is treated as a numeric prefix. */
    public static Optional<ToolVersion> resolve(Collection<ToolVersion> versions, String spec) {
        String wanted = spec == null ? "" : spec.trim();
        List<ToolVersion> ordered = sort(versions);
        for (ToolVersion item : ordered) {
            if (item.version() != null && item.version().equalsIgnoreCase(wanted)) {
                return Optional.of(item);
            }
        }
        return ordered.stream()
                .filter(item -> JavaVersion.parse(item.version()).matches(wanted))
                .findFirst();
    }
}
