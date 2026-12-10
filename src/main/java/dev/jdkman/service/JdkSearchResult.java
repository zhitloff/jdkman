package dev.jdkman.service;

import java.util.List;

import dev.jdkman.catalog.JdkPackage;

/**
 * Packages returned by {@code jdk search} plus the vendors that could not be
 * reached, so the shell can report a partial result instead of hiding it.
 */
public record JdkSearchResult(List<JdkPackage> packages, List<String> failedVendors) {

    public JdkSearchResult {
        packages = packages == null ? List.of() : List.copyOf(packages);
        failedVendors = failedVendors == null ? List.of() : List.copyOf(failedVendors);
    }

    public static JdkSearchResult of(List<JdkPackage> packages) {
        return new JdkSearchResult(packages, List.of());
    }
}
