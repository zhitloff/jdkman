package dev.jdkman.install;

/** Resolved install request for a JDK. */
public record InstallRequest(String distro, String version, boolean ea, String arch) {

    public InstallRequest {
        distro = blankToNull(distro);
        version = version == null ? "" : version.trim();
        arch = blankToNull(arch);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
