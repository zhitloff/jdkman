package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import tools.jackson.core.type.TypeReference;

import dev.jdkman.domain.DistroAliases;
import dev.jdkman.domain.JavaVersion;
import dev.jdkman.domain.Platform;
import dev.jdkman.fetch.FetchException;
import dev.jdkman.fetch.HttpFetcher;

/**
 * JDKs published as GitHub release assets. SAP Machine, IBM Semeru, GraalVM,
 * Liberica, Dragonwell and Kona all provide official release feeds there.
 */
public final class GithubReleaseJdkCatalog implements JdkCatalog {

    private static final int METADATA_LIMIT = 32 * 1024 * 1024;
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 3;
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final List<String> EXCLUDED = List.of(
            "sha256", "sha512", "sha1", "md5", "symbols", "debug", "static",
            "jmods", "jre", "sources", "source", "testimage", "tests",
            "javadoc", "docs", "metadata", "installer", ".msi", ".pkg", ".deb",
            ".rpm", "-src", "_src", "full", "lite");

    private final HttpFetcher http;
    private final String apiBaseUrl;
    private final GithubVendor vendor;
    private final Duration cacheTtl;
    private final Map<String, CachedReleases> cache = new ConcurrentHashMap<>();
    private final Map<String, JdkDetail> details = new ConcurrentHashMap<>();

    public GithubReleaseJdkCatalog(
            HttpFetcher http, String apiBaseUrl, GithubVendor vendor) {
        this(http, apiBaseUrl, vendor, CACHE_TTL);
    }

    public GithubReleaseJdkCatalog(
            HttpFetcher http, String apiBaseUrl, GithubVendor vendor, Duration cacheTtl) {
        this.http = Objects.requireNonNull(http, "http");
        this.apiBaseUrl = CatalogSupport.normalizeBaseUrl(apiBaseUrl);
        this.vendor = Objects.requireNonNull(vendor, "vendor");
        this.cacheTtl = cacheTtl == null ? CACHE_TTL : cacheTtl;
    }

    @Override
    public List<JdkPackage> search(SearchOptions options) throws IOException {
        SearchOptions filters = options == null ? SearchOptions.defaults() : options;
        if (!supports(filters.distro())) {
            return List.of();
        }

        Platform platform = Platform.current();
        String os = CatalogSupport.firstNonBlank(filters.os(), platform.os());
        String arch = CatalogSupport.firstNonBlank(filters.arch(), platform.arch());
        String archive = CatalogSupport.firstNonBlank(filters.archive(), platform.archive());
        String version = filters.version() == null ? "" : filters.version();
        JavaVersion spec = JavaVersion.parse(version);
        boolean wantEa = filters.ea() || spec.ea();
        boolean deep = filters.all()
                || spec.nums().size() > 2
                || (spec.major() > 0 && vendor.featureMajors().isEmpty());
        int pages = deep ? MAX_PAGES : 1;

        List<String> repos = repos(spec.major());
        List<JdkPackage> out = new ArrayList<>();
        IOException lastError = null;
        for (String repo : repos) {
            List<GithubRelease> releases;
            try {
                releases = releases(repo, pages);
            } catch (IOException e) {
                if (spec.major() > 0) {
                    throw e;
                }
                lastError = e;
                continue;
            }
            for (GithubRelease release : releases) {
                if (Boolean.TRUE.equals(release.draft()) || release.tagName() == null) {
                    continue;
                }
                boolean pre = Boolean.TRUE.equals(release.prerelease());
                if (pre && !wantEa) {
                    continue;
                }
                GithubAsset asset = bestAsset(
                        release.assets(), os, arch, archive, filters.libc());
                if (asset == null) {
                    continue;
                }
                String releaseVersion = versionOf(release, asset);
                if (releaseVersion.isBlank()) {
                    continue;
                }
                if (!version.isEmpty()
                        && !JavaVersion.parse(releaseVersion).matches(version)) {
                    continue;
                }
                out.add(toPackage(release, asset, releaseVersion, repo, os, arch, archive, pre));
            }
        }
        if (out.isEmpty() && lastError != null) {
            throw lastError;
        }
        return out;
    }

    @Override
    public JdkDetail detail(String id) throws IOException {
        JdkDetail cached = id == null ? null : details.get(id);
        if (cached != null) {
            return cached;
        }
        String[] parts = id == null ? new String[0] : id.split(":", 5);
        if (parts.length != 5 || !"github".equals(parts[0])) {
            throw new IllegalArgumentException("not a GitHub JDK package id: " + id);
        }
        String repo = parts[2];
        String tag = decode(parts[3]);
        String assetName = decode(parts[4]);
        URI uri = URI.create(apiBaseUrl + "/repos/" + repo + "/releases/tags/"
                + CatalogSupport.encodePath(tag));
        GithubRelease release = http.getJson(uri, GithubRelease.class, METADATA_LIMIT);
        GithubAsset asset = release.assets() == null
                ? null
                : release.assets().stream()
                        .filter(item -> assetName.equals(item.name()))
                        .findFirst()
                        .orElse(null);
        if (asset == null) {
            throw new FetchException("asset " + assetName + " is gone from " + repo, false);
        }
        JdkDetail detail = toDetail(asset, release);
        details.put(id, detail);
        return detail;
    }

    @Override
    public List<Distribution> distributions() {
        return List.of(new Distribution(
                vendor.displayName(),
                vendor.distribution(),
                vendor.owner(),
                "https://github.com/" + vendor.owner(),
                true,
                true,
                true,
                vendor.distribution().equals("graalvm"),
                vendor.aliases()));
    }

    @Override
    public void invalidate() {
        cache.clear();
    }

    private List<String> repos(int major) {
        if (major > 0) {
            return List.of(vendor.repoForMajor().apply(major));
        }
        if (vendor.featureMajors().isEmpty()) {
            return List.of(vendor.repoForMajor().apply(0));
        }
        return vendor.featureMajors().stream()
                .map(vendor.repoForMajor())
                .distinct()
                .toList();
    }

    private List<GithubRelease> releases(String repo, int pages) throws IOException {
        CachedReleases cached = cache.get(repo);
        if (cached != null && Instant.now().isBefore(cached.expires())) {
            return cached.releases();
        }

        List<GithubRelease> out = new ArrayList<>();
        for (int page = 0; page < pages; page++) {
            URI uri = URI.create(apiBaseUrl + "/repos/" + repo
                    + "/releases?per_page=" + PAGE_SIZE + "&page=" + page);
            List<GithubRelease> batch = http.getJson(
                    uri, new TypeReference<List<GithubRelease>>() {
                    }, METADATA_LIMIT);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            out.addAll(batch);
            if (batch.size() < PAGE_SIZE) {
                break;
            }
        }
        List<GithubRelease> releases = List.copyOf(out);
        cache.put(repo, new CachedReleases(Instant.now().plus(cacheTtl), releases));
        return releases;
    }

    private JdkPackage toPackage(
            GithubRelease release,
            GithubAsset asset,
            String version,
            String repo,
            String os,
            String arch,
            String archive,
            boolean pre) {
        String id = id(repo, release.tagName(), asset.name());
        JavaVersion parsed = JavaVersion.parse(version);
        details.put(id, toDetail(asset, release));
        return new JdkPackage(
                id,
                vendor.distribution(),
                parsed.major(),
                version,
                pre ? "ea" : "ga",
                CatalogSupport.ltsTerm(parsed.major()),
                "jdk",
                archive,
                os,
                null,
                arch,
                asset.name(),
                asset.size(),
                new JdkLinks(null, asset.browserDownloadUrl()));
    }

    private String id(String repo, String tag, String assetName) {
        return "github:" + vendor.distribution() + ":" + repo + ":"
                + encode(tag) + ":" + encode(assetName);
    }

    private String versionOf(GithubRelease release, GithubAsset asset) {
        if (vendor.assetVersionPattern() != null && asset != null) {
            Matcher matcher = vendor.assetVersionPattern().matcher(asset.name());
            if (matcher.find()) {
                return cleanVersion(matcher.group(1));
            }
        }
        return cleanVersion(vendor.tagVersion().apply(release.tagName()));
    }

    private static String cleanVersion(String value) {
        if (value == null) {
            return "";
        }
        String result = value.trim();
        if (result.startsWith("v")) {
            result = result.substring(1);
        }
        result = result.replaceFirst("(?i)-ga$", "");
        result = result.replaceFirst("(?i)-ea$", "-ea");
        return result;
    }

    private static GithubAsset bestAsset(
            List<GithubAsset> assets,
            String os,
            String arch,
            String archive,
            String libc) {
        if (assets == null || assets.isEmpty()) {
            return null;
        }
        List<String> osTokens = osTokens(os);
        List<String> archTokens = archTokens(arch);
        if (osTokens.isEmpty() || archTokens.isEmpty()) {
            return null;
        }
        boolean musl = libc != null && libc.equalsIgnoreCase("musl");
        List<ScoredAsset> candidates = new ArrayList<>();
        for (GithubAsset asset : assets) {
            if (asset == null || asset.name() == null || asset.browserDownloadUrl() == null) {
                continue;
            }
            String name = asset.name().toLowerCase(Locale.ROOT);
            if (!name.endsWith("." + archive.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (EXCLUDED.stream().anyMatch(name::contains)) {
                continue;
            }
            if (!musl && (name.contains("musl") || name.contains("alpine"))) {
                continue;
            }
            if (osTokens.stream().noneMatch(name::contains)) {
                continue;
            }
            if (archTokens.stream().noneMatch(name::contains)) {
                continue;
            }
            int score = 0;
            if (name.contains("jdk")) {
                score += 100;
            }
            if (name.contains("bin")) {
                score += 20;
            }
            if (name.contains("signed") || name.contains("notarized")) {
                score += 5;
            }
            score -= name.length() / 1000;
            candidates.add(new ScoredAsset(score, asset));
        }
        return candidates.stream()
                .max(Comparator.comparingInt(ScoredAsset::score))
                .map(ScoredAsset::asset)
                .orElse(null);
    }

    private JdkDetail toDetail(GithubAsset asset, GithubRelease release) {
        String checksum = null;
        String checksumType = null;
        String checksumUri = null;
        if (asset.digest() != null && asset.digest().startsWith("sha256:")) {
            checksum = asset.digest().substring("sha256:".length());
            checksumType = "sha256";
        } else {
            Optional<GithubAsset> companion = companionChecksum(asset, release);
            if (companion.isPresent()) {
                checksumUri = companion.get().browserDownloadUrl();
                String name = companion.get().name().toLowerCase(Locale.ROOT);
                checksumType = name.endsWith(".md5") ? "md5" : "sha256";
            }
        }
        return new JdkDetail(
                asset.name(),
                asset.browserDownloadUrl(),
                checksum,
                checksumType,
                checksumUri,
                null);
    }

    private static Optional<GithubAsset> companionChecksum(
            GithubAsset asset, GithubRelease release) {
        if (release.assets() == null || asset.name() == null) {
            return Optional.empty();
        }
        List<String> names = List.of(
                asset.name() + ".sha256",
                asset.name() + ".sha256.txt",
                asset.name() + ".md5");
        for (GithubAsset candidate : release.assets()) {
            if (candidate.name() != null && names.contains(candidate.name())) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private boolean supports(String distro) {
        String value = DistroAliases.apiValue(distro);
        if (value.isEmpty()) {
            return false;
        }
        if (vendor.distribution().equals(value)) {
            return true;
        }
        return vendor.aliases().stream().anyMatch(value::equals);
    }

    private static List<String> osTokens(String os) {
        return switch (os == null ? "" : os.toLowerCase(Locale.ROOT)) {
            case "macos", "mac", "darwin" -> List.of(
                    "macos", "macosx", "osx", "darwin", "_mac_", "-mac-", "_mac.", "-mac.");
            case "linux" -> List.of("linux");
            case "windows" -> List.of(
                    "windows", "win64", "win32", "_win_", "-win-", "_win.", "-win.");
            default -> List.of();
        };
    }

    private static List<String> archTokens(String arch) {
        return switch (arch == null ? "" : arch.toLowerCase(Locale.ROOT)) {
            case "x64", "amd64", "x86_64" -> List.of("x64", "x86_64", "amd64", "x86-64");
            case "aarch64", "arm64" -> List.of("aarch64", "arm64");
            case "x86", "i386", "i686" -> List.of("x86", "i386", "i686");
            default -> List.of();
        };
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private record CachedReleases(Instant expires, List<GithubRelease> releases) {
    }

    private record ScoredAsset(int score, GithubAsset asset) {
    }

    public record GithubVendor(
            String distribution,
            String displayName,
            String owner,
            List<String> aliases,
            Function<Integer, String> repoForMajor,
            List<Integer> featureMajors,
            Function<String, String> tagVersion,
            Pattern assetVersionPattern) {

        public GithubVendor {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            featureMajors = featureMajors == null ? List.of() : List.copyOf(featureMajors);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GithubRelease(
            @JsonProperty("tag_name") String tagName,
            @JsonProperty("name") String name,
            @JsonProperty("draft") Boolean draft,
            @JsonProperty("prerelease") Boolean prerelease,
            @JsonProperty("assets") List<GithubAsset> assets) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GithubAsset(
            @JsonProperty("name") String name,
            @JsonProperty("browser_download_url") String browserDownloadUrl,
            @JsonProperty("size") Long size,
            @JsonProperty("digest") String digest) {
    }
}
