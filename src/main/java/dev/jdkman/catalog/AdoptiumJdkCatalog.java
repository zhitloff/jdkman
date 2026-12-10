package dev.jdkman.catalog;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import tools.jackson.core.type.TypeReference;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.domain.DistroAliases;
import dev.jdkman.domain.JavaVersion;
import dev.jdkman.domain.Platform;
import dev.jdkman.fetch.FetchException;
import dev.jdkman.fetch.HttpFetcher;

/**
 * JDK catalog backed by the public Adoptium API. It serves Eclipse Temurin
 * builds without going through Foojay, so it works on networks where only the
 * vendor endpoints are reachable.
 */
public final class AdoptiumJdkCatalog implements JdkCatalog {

    public static final String DISTRIBUTION = "temurin";

    private static final String API = "/v3";
    private static final int METADATA_LIMIT = 32 * 1024 * 1024;
    private static final int PAGE_SIZE = 50;
    private static final int MAX_PAGES = 10;
    private static final int PARALLEL_REQUESTS = 6;
    private static final Duration INITIAL_LOAD_TIMEOUT = Duration.ofSeconds(6);
    private static final Pattern RELEASE_VERSION =
            Pattern.compile("^(\\d+)\\+([0-9]+)(-ea.*)?$");

    private final HttpFetcher http;
    private final String baseUrl;
    private final Duration initialLoadTimeout;
    private final Map<String, JdkDetail> details = new ConcurrentHashMap<>();

    public AdoptiumJdkCatalog(HttpFetcher http, CatalogProperties properties) {
        this(http, properties.adoptiumBaseUrl());
    }

    public AdoptiumJdkCatalog(HttpFetcher http, String baseUrl) {
        this(http, baseUrl, INITIAL_LOAD_TIMEOUT);
    }

    AdoptiumJdkCatalog(HttpFetcher http, String baseUrl, Duration initialLoadTimeout) {
        this.http = Objects.requireNonNull(http, "http");
        this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl").trim();
        this.initialLoadTimeout = initialLoadTimeout == null
                ? INITIAL_LOAD_TIMEOUT
                : initialLoadTimeout;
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
        String adoptiumOs = adoptiumOs(os);
        String adoptiumArch = adoptiumArch(arch);
        if (adoptiumOs == null || adoptiumArch == null) {
            return List.of();
        }

        String version = filters.version();
        JavaVersion spec = JavaVersion.parse(version);
        boolean wantEa = filters.ea() || spec.ea();
        List<AdoptiumRelease> releases;

        if (spec.major() > 0 && spec.nums().size() <= 2) {
            releases = fetchLatest(spec.major(), wantEa, filters.all(),
                    adoptiumOs, adoptiumArch);
        } else if (spec.major() > 0) {
            releases = fetchRange(spec.major(), version, wantEa, filters.all(),
                    adoptiumOs, adoptiumArch);
        } else {
            releases = fetchAllLatest(wantEa, adoptiumOs, adoptiumArch);
        }

        List<JdkPackage> out = new ArrayList<>(releases.size());
        for (AdoptiumRelease release : releases) {
            JdkPackage item = toPackage(release, os, arch, archive,
                    adoptiumOs, adoptiumArch);
            if (item == null) {
                continue;
            }
            if (!version.isEmpty() && !JavaVersion.parse(item.javaVersion()).matches(version)) {
                continue;
            }
            out.add(item);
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
        if (parts.length != 5 || !"adoptium".equals(parts[0])) {
            throw new FetchException("unknown JDK package " + id, false);
        }
        String releaseName = parts[1];
        String os = parts[2];
        String arch = parts[3];
        String archive = parts[4];

        Map<String, String> query = new LinkedHashMap<>();
        query.put("os", os);
        query.put("architecture", arch);
        query.put("image_type", "jdk");
        query.put("heap_size", "normal");
        query.put("vendor", "eclipse");
        URI uri = URI.create(baseUrl + API + "/assets/release_name/eclipse/"
                + CatalogSupport.encodePath(releaseName) + "?"
                + CatalogSupport.encode(query));
        AdoptiumRelease release = http.getJson(uri, AdoptiumRelease.class, METADATA_LIMIT);
        AdoptiumBinary binary = bestBinary(release, arch, os, archive);
        if (binary == null || binary.packageInfo() == null
                || !CatalogSupport.notBlank(binary.packageInfo().link())) {
            throw new FetchException("no " + archive + " archive for " + releaseName, false);
        }
        JdkDetail detail = toDetail(binary.packageInfo());
        details.put(id, detail);
        return detail;
    }

    @Override
    public List<Distribution> distributions() {
        return List.of(new Distribution(
                "Temurin",
                DISTRIBUTION,
                "eclipse_foundation",
                "https://adoptium.net",
                true,
                true,
                true,
                false,
                List.of("adoptium", "temurin", "adoptopenjdk")));
    }

    private List<AdoptiumRelease> fetchLatest(
            int feature, boolean wantEa, boolean all, String os, String arch) throws IOException {
        List<AdoptiumRelease> releases = new ArrayList<>();
        releases.addAll(fetchPageOrEmpty(feature, "ga", 0, all ? PAGE_SIZE : 1, os, arch));
        if (all) {
            releases.addAll(fetchRemainingPages(feature, "ga", os, arch));
        }
        if (wantEa) {
            releases.addAll(fetchPageOrEmpty(feature, "ea", 0, all ? PAGE_SIZE : 1, os, arch));
            if (all) {
                releases.addAll(fetchRemainingPages(feature, "ea", os, arch));
            }
        }
        return releases;
    }

    private List<AdoptiumRelease> fetchRange(
            int feature, String version, boolean wantEa, boolean all, String os, String arch)
            throws IOException {
        List<AdoptiumRelease> out = new ArrayList<>();
        collectMatching(out, feature, "ga", version, all, os, arch);
        if (wantEa) {
            collectMatching(out, feature, "ea", version, all, os, arch);
        }
        return out;
    }

    private void collectMatching(
            List<AdoptiumRelease> out,
            int feature,
            String releaseType,
            String version,
            boolean all,
            String os,
            String arch) throws IOException {
        for (int page = 0; page < MAX_PAGES; page++) {
            List<AdoptiumRelease> batch =
                    fetchPageOrEmpty(feature, releaseType, page, PAGE_SIZE, os, arch);
            for (AdoptiumRelease release : batch) {
                String candidate = normalizeVersion(
                        release.resolvedVersion(), release.releaseName());
                if (!candidate.isEmpty()
                        && JavaVersion.parse(candidate).matches(version)) {
                    out.add(release);
                }
            }
            if (!all && !out.isEmpty()) {
                return;
            }
            if (batch.size() < PAGE_SIZE) {
                return;
            }
        }
    }

    private List<AdoptiumRelease> fetchRemainingPages(
            int feature, String releaseType, String os, String arch) {
        List<AdoptiumRelease> out = new ArrayList<>();
        for (int page = 1; page < MAX_PAGES; page++) {
            try {
                List<AdoptiumRelease> batch =
                        fetchPage(feature, releaseType, page, PAGE_SIZE, os, arch);
                out.addAll(batch);
                if (batch.size() < PAGE_SIZE) {
                    break;
                }
            } catch (IOException e) {
                break;
            }
        }
        return out;
    }

    private List<AdoptiumRelease> fetchAllLatest(boolean wantEa, String os, String arch)
            throws IOException {
        AvailableReleases available = availableReleases();
        List<Integer> features = available.availableReleases() == null
                ? List.of()
                : available.availableReleases();
        Integer newest = available.mostRecentFeatureVersion();

        List<FeatureRequest> requests = new ArrayList<>();
        for (Integer feature : features) {
            if (feature != null) {
                requests.add(new FeatureRequest(feature, "ga"));
            }
        }
        if (wantEa && newest != null && !features.contains(newest)) {
            requests.add(new FeatureRequest(newest, "ea"));
        }
        if (requests.isEmpty()) {
            return List.of();
        }

        List<AdoptiumRelease> out = new ArrayList<>();
        IOException lastError = null;
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.min(PARALLEL_REQUESTS, requests.size()));
        try {
            ExecutorCompletionService<List<AdoptiumRelease>> completion =
                    new ExecutorCompletionService<>(pool);
            Map<Future<List<AdoptiumRelease>>, FeatureRequest> pending = new LinkedHashMap<>();
            for (FeatureRequest request : requests) {
                pending.put(completion.submit(() ->
                        fetchPage(request.feature(), request.releaseType(), 0, 1, os, arch)),
                        request);
            }
            long deadline = System.nanoTime() + initialLoadTimeout.toNanos();
            while (!pending.isEmpty()) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    break;
                }
                Future<List<AdoptiumRelease>> future;
                try {
                    future = completion.poll(remaining, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                }
                if (future == null) {
                    break;
                }
                pending.remove(future);
                try {
                    out.addAll(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                } catch (ExecutionException e) {
                    IOException failure = unwrap(e);
                    if (!CatalogSupport.isNotFound(failure)) {
                        lastError = failure;
                    }
                }
            }
            // Features slower than the fast window are fetched here rather than
            // dropped, so the listing never hides a whole major version.
            for (FeatureRequest request : pending.values()) {
                try {
                    out.addAll(fetchPageOrEmpty(
                            request.feature(), request.releaseType(), 0, 1, os, arch));
                } catch (IOException e) {
                    lastError = e;
                }
            }
        } finally {
            pool.shutdownNow();
        }

        if (out.isEmpty() && lastError != null) {
            throw lastError;
        }
        return out;
    }

    private AvailableReleases availableReleases() throws IOException {
        URI uri = URI.create(baseUrl + API + "/info/available_releases");
        return http.getJson(uri, AvailableReleases.class, METADATA_LIMIT);
    }

    private List<AdoptiumRelease> fetchPageOrEmpty(
            int feature, String releaseType, int page, int pageSize, String os, String arch)
            throws IOException {
        try {
            return fetchPage(feature, releaseType, page, pageSize, os, arch);
        } catch (FetchException e) {
            if (CatalogSupport.isNotFound(e)) {
                return List.of();
            }
            throw e;
        }
    }

    private List<AdoptiumRelease> fetchPage(
            int feature, String releaseType, int page, int pageSize, String os, String arch)
            throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("os", os);
        query.put("architecture", arch);
        query.put("image_type", "jdk");
        query.put("heap_size", "normal");
        query.put("vendor", "eclipse");
        query.put("page", String.valueOf(page));
        query.put("page_size", String.valueOf(pageSize));
        query.put("sort_order", "DESC");
        URI uri = URI.create(baseUrl + API + "/assets/feature_releases/"
                + feature + "/" + releaseType + "?" + CatalogSupport.encode(query));
        List<AdoptiumRelease> releases =
                http.getJson(uri, new TypeReference<List<AdoptiumRelease>>() {
                }, METADATA_LIMIT);
        return releases == null ? List.of() : releases;
    }

    private JdkPackage toPackage(
            AdoptiumRelease release,
            String os,
            String arch,
            String archive,
            String adoptiumOs,
            String adoptiumArch) {
        if (release == null || release.releaseName() == null) {
            return null;
        }
        AdoptiumBinary binary = bestBinary(
                release, adoptiumArch, adoptiumOs, archive);
        if (binary == null || binary.packageInfo() == null) {
            return null;
        }
        AdoptiumPackage pkg = binary.packageInfo();
        if (!CatalogSupport.notBlank(pkg.link())) {
            return null;
        }
        String javaVersion = normalizeVersion(release.resolvedVersion(), release.releaseName());
        if (javaVersion.isEmpty()) {
            return null;
        }
        String id = id(release.releaseName(), adoptiumOs, adoptiumArch, archive);
        details.put(id, toDetail(pkg));
        Integer major = release.resolvedVersion() == null
                ? null
                : release.resolvedVersion().major();
        return new JdkPackage(
                id,
                DISTRIBUTION,
                major,
                javaVersion,
                releaseType(release, javaVersion),
                termOfSupport(release.resolvedVersion(), major),
                "jdk",
                archive,
                os,
                null,
                arch,
                pkg.name(),
                pkg.size(),
                new JdkLinks(pkg.metadataLink(), pkg.link()));
    }

    private static JdkDetail toDetail(AdoptiumPackage pkg) {
        return new JdkDetail(
                pkg.name(),
                pkg.link(),
                pkg.checksum(),
                CatalogSupport.notBlank(pkg.checksum()) ? "sha256" : null,
                pkg.checksumLink(),
                pkg.signatureLink());
    }

    private static AdoptiumBinary bestBinary(
            AdoptiumRelease release, String arch, String os, String archive) {
        if (release == null) {
            return null;
        }
        for (AdoptiumBinary binary : release.allBinaries()) {
            if (binary == null || binary.packageInfo() == null) {
                continue;
            }
            if (!CatalogSupport.notBlank(binary.packageInfo().link())
                    || !CatalogSupport.notBlank(binary.packageInfo().name())) {
                continue;
            }
            if (CatalogSupport.notBlank(binary.architecture())
                    && !binary.architecture().equalsIgnoreCase(arch)) {
                continue;
            }
            if (CatalogSupport.notBlank(binary.os())
                    && !binary.os().equalsIgnoreCase(os)) {
                continue;
            }
            if (CatalogSupport.notBlank(binary.imageType())
                    && !"jdk".equalsIgnoreCase(binary.imageType())) {
                continue;
            }
            if (archive != null && !archive.isEmpty()
                    && !binary.packageInfo().name().toLowerCase(Locale.ROOT)
                            .endsWith("." + archive.toLowerCase(Locale.ROOT))) {
                continue;
            }
            return binary;
        }
        return null;
    }

    private static String releaseType(AdoptiumRelease release, String javaVersion) {
        if (CatalogSupport.notBlank(release.releaseType())) {
            return release.releaseType().toLowerCase(Locale.ROOT);
        }
        return JavaVersion.parse(javaVersion).ea() ? "ea" : "ga";
    }

    private static String termOfSupport(AdoptiumVersion version, Integer major) {
        if (version != null && "LTS".equalsIgnoreCase(version.optional())) {
            return "lts";
        }
        if (major != null && CatalogSupport.LTS_FEATURES.contains(major)) {
            return "lts";
        }
        return null;
    }

    static String normalizeVersion(AdoptiumVersion version, String releaseName) {
        if (version != null) {
            Integer major = version.major();
            String semver = version.semver();
            if (major != null && major <= 8 && semver != null
                    && semver.matches("\\d+\\.\\d+\\.\\d+\\+\\d+")) {
                return semver;
            }
            String raw = version.openjdkVersion();
            if (raw != null && !raw.isBlank()) {
                if (raw.startsWith("1.") && major != null && version.security() != null) {
                    int build = version.build() == null ? 0 : version.build();
                    return major + ".0." + version.security() + "+" + build;
                }
                return raw.replaceAll("-LTS$", "");
            }
        }
        String name = releaseName == null ? "" : releaseName.replaceFirst("^jdk-?", "");
        Matcher matcher = RELEASE_VERSION.matcher(name);
        if (matcher.matches()) {
            return matcher.group(3) == null
                    ? name
                    : matcher.group(1) + "-ea+" + matcher.group(2);
        }
        return name;
    }

    private static String id(String releaseName, String os, String arch, String archive) {
        return "adoptium:" + releaseName + ":" + os + ":" + arch + ":" + archive;
    }

    private static boolean supports(String distro) {
        String value = DistroAliases.apiValue(distro);
        return value.isEmpty() || DISTRIBUTION.equals(value);
    }

    private static String adoptiumOs(String os) {
        if ("aix".equalsIgnoreCase(os)) {
            return "aix";
        }
        String key = CatalogSupport.osKey(os);
        return "macos".equals(key) ? "mac" : key;
    }

    private static String adoptiumArch(String arch) {
        return CatalogSupport.archKey(arch);
    }

    private static IOException unwrap(ExecutionException exception) {
        Throwable cause = exception.getCause();
        if (cause instanceof IOException io) {
            return io;
        }
        if (cause instanceof UncheckedIOException unchecked) {
            return unchecked.getCause();
        }
        return new FetchException("catalog request failed", cause, false);
    }

    private record FeatureRequest(int feature, String releaseType) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AvailableReleases(
            @JsonProperty("available_releases") List<Integer> availableReleases,
            @JsonProperty("most_recent_feature_version") Integer mostRecentFeatureVersion) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AdoptiumRelease(
            @JsonProperty("release_name") String releaseName,
            @JsonProperty("release_type") String releaseType,
            @JsonProperty("version") AdoptiumVersion version,
            @JsonProperty("version_data") AdoptiumVersion versionData,
            @JsonProperty("binary") AdoptiumBinary binary,
            @JsonProperty("binaries") List<AdoptiumBinary> binaries) {

        AdoptiumVersion resolvedVersion() {
            return version != null ? version : versionData;
        }

        List<AdoptiumBinary> allBinaries() {
            if (binaries != null && !binaries.isEmpty()) {
                return binaries;
            }
            return binary == null ? List.of() : List.of(binary);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AdoptiumVersion(
            @JsonProperty("build") Integer build,
            @JsonProperty("major") Integer major,
            @JsonProperty("security") Integer security,
            @JsonProperty("openjdk_version") String openjdkVersion,
            @JsonProperty("optional") String optional,
            @JsonProperty("semver") String semver) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AdoptiumBinary(
            @JsonProperty("architecture") String architecture,
            @JsonProperty("os") String os,
            @JsonProperty("image_type") String imageType,
            @JsonProperty("jvm_impl") String jvmImpl,
            @JsonProperty("package") AdoptiumPackage packageInfo,
            @JsonProperty("installer") AdoptiumPackage installer) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AdoptiumPackage(
            @JsonProperty("name") String name,
            @JsonProperty("link") String link,
            @JsonProperty("checksum") String checksum,
            @JsonProperty("checksum_link") String checksumLink,
            @JsonProperty("metadata_link") String metadataLink,
            @JsonProperty("signature_link") String signatureLink,
            @JsonProperty("size") Long size) {
    }
}
