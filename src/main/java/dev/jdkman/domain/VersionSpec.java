package dev.jdkman.domain;

import java.util.Locale;

/**
 * Parsed "distro@version" request. {@code distro} is null when the user did not
 * name a vendor explicitly.
 */
public record VersionSpec(String distro, String version) {

    public VersionSpec {
        distro = blankToNull(distro);
        version = version == null ? "" : version.trim();
    }

    public static VersionSpec parse(String value) {
        String text = value == null ? "" : value.trim();

        int at = text.indexOf('@');
        if (at >= 0) {
            String distro = text.substring(0, at).trim();
            String version = text.substring(at + 1).trim();
            return new VersionSpec(distro.isEmpty() ? null : DistroAliases.normalize(distro), version);
        }

        String lower = text.toLowerCase(Locale.ROOT);
        for (String name : DistroAliases.namesByLengthDescending()) {
            if (lower.startsWith(name + "-")) {
                return new VersionSpec(
                        DistroAliases.normalize(name),
                        text.substring(name.length() + 1));
            }
        }

        return new VersionSpec(null, text);
    }

    public boolean hasDistro() {
        return distro != null && !distro.isBlank();
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
