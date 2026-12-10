package dev.jdkman.catalog;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.jdkman.fetch.HttpFetcher;

/**
 * Amazon Corretto builds through the official permanent download URLs.
 */
public final class CorrettoJdkCatalog extends AliasJdkCatalog {

    public static final String DISTRIBUTION = "corretto";

    private static final List<Integer> FEATURE_MAJORS = List.of(8, 11, 17, 21, 25, 27);
    private static final Pattern VERSION =
            Pattern.compile("amazon-corretto-([0-9]+(?:\\.[0-9]+)+)-");

    public CorrettoJdkCatalog(HttpFetcher http) {
        this(http, "https://corretto.aws", FEATURE_MAJORS);
    }

    public CorrettoJdkCatalog(HttpFetcher http, String baseUrl) {
        this(http, baseUrl, FEATURE_MAJORS);
    }

    public CorrettoJdkCatalog(HttpFetcher http, String baseUrl, List<Integer> majors) {
        super(http, baseUrl, majors, FEATURE_MAJORS);
    }

    @Override
    protected String distribution() {
        return DISTRIBUTION;
    }

    @Override
    protected String displayName() {
        return "Amazon Corretto";
    }

    @Override
    protected String vendor() {
        return "amazon";
    }

    @Override
    protected String website() {
        return "https://aws.amazon.com/corretto/";
    }

    @Override
    protected List<String> aliases() {
        return List.of("amazon", "corretto");
    }

    @Override
    protected String aliasDirectory() {
        return "/downloads/latest/";
    }

    @Override
    protected String filename(int major, String os, String arch, String archive) {
        return "amazon-corretto-" + major + "-" + arch + "-" + os + "-jdk." + archive;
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
            case "x86", "i386", "i686" -> "x86";
            default -> null;
        };
    }

    @Override
    protected String unavailableMessage(int major) {
        return "Corretto " + major + " is no longer available";
    }

    @Override
    protected String checksumUri(String filename) {
        return baseUrl() + "/downloads/latest_sha256/" + filename;
    }

    @Override
    protected JdkDetail toDetail(Resolved item) {
        return new JdkDetail(
                item.filename(),
                item.downloadUri(),
                null,
                "sha256",
                item.checksumUri(),
                null);
    }
}
