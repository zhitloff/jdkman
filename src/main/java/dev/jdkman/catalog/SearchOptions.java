package dev.jdkman.catalog;

import dev.jdkman.domain.Platform;

/** Filters for a Foojay /packages request. */
public record SearchOptions(
        String distro,
        String version,
        boolean ea,
        String arch,
        String os,
        String archive,
        String libc,
        boolean all) {

    public SearchOptions {
        distro = blankToNull(distro);
        version = version == null ? "" : version.trim();
        arch = blankToNull(arch);
        os = blankToNull(os);
        archive = blankToNull(archive);
        libc = blankToNull(libc);
    }

    public static SearchOptions defaults() {
        Platform platform = Platform.current();
        return new SearchOptions(
                null, "", false,
                platform.arch(), platform.os(), platform.archive(), null, false);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
