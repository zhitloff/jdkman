package dev.jdkman.catalog;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.jdkman.fetch.HttpFetcher;

/** Microsoft Build of OpenJDK through the official {@code aka.ms} links. */
public final class MicrosoftJdkCatalog extends AliasJdkCatalog {

    public static final String DISTRIBUTION = "microsoft";

    private static final List<Integer> FEATURE_MAJORS = List.of(8, 11, 17, 21, 25, 27);
    private static final Pattern VERSION =
            Pattern.compile("microsoft-jdk-([0-9]+(?:\\.[0-9]+)+)-");

    public MicrosoftJdkCatalog(HttpFetcher http) {
        this(http, "https://aka.ms", FEATURE_MAJORS);
    }

    public MicrosoftJdkCatalog(HttpFetcher http, String baseUrl) {
        this(http, baseUrl, FEATURE_MAJORS);
    }

    public MicrosoftJdkCatalog(HttpFetcher http, String baseUrl, List<Integer> majors) {
        super(http, baseUrl, majors, FEATURE_MAJORS);
    }

    @Override
    protected String distribution() {
        return DISTRIBUTION;
    }

    @Override
    protected String displayName() {
        return "Microsoft OpenJDK";
    }

    @Override
    protected String vendor() {
        return "microsoft";
    }

    @Override
    protected String website() {
        return "https://learn.microsoft.com/java/openjdk/download";
    }

    @Override
    protected List<String> aliases() {
        return List.of("microsoft", "ms");
    }

    @Override
    protected String aliasDirectory() {
        return "/download-jdk/";
    }

    @Override
    protected String filename(int major, String os, String arch, String archive) {
        return "microsoft-jdk-" + major + "-" + os + "-" + arch + "." + archive;
    }

    @Override
    protected Pattern versionPattern() {
        return VERSION;
    }

    @Override
    protected String mapOs(String os) {
        return switch (os == null ? "" : os.toLowerCase(Locale.ROOT)) {
            case "macos", "mac", "darwin" -> "macos";
            case "windows" -> "windows";
            case "linux" -> "linux";
            default -> null;
        };
    }

    @Override
    protected String mapArch(String arch) {
        return switch (arch == null ? "" : arch.toLowerCase(Locale.ROOT)) {
            case "x64", "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "aarch64";
            default -> null;
        };
    }

    @Override
    protected String unavailableMessage(int major) {
        return "Microsoft JDK " + major + " is no longer available";
    }

    @Override
    protected JdkDetail toDetail(Resolved item) {
        return new JdkDetail(
                item.filename(),
                item.downloadUri(),
                null,
                null,
                null,
                null);
    }
}
