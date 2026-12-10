package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.jdkman.domain.JavaVersion;
import dev.jdkman.domain.Platform;
import dev.jdkman.fetch.FetchException;
import dev.jdkman.fetch.HttpFetcher;

/**
 * Base for vendors that publish a permanent "latest" alias which redirects to a
 * versioned artifact. A HEAD request follows the redirect and exposes both the
 * real version and the archive size.
 */
public abstract class AliasJdkCatalog implements JdkCatalog {

    private static final Duration RESOLVE_TIMEOUT = Duration.ofSeconds(8);

    private final HttpFetcher http;
    private final String baseUrl;
    private final List<Integer> majors;
    private final Map<String, Resolved> resolved = new ConcurrentHashMap<>();

    protected AliasJdkCatalog(
            HttpFetcher http,
            String baseUrl,
            List<Integer> majors,
            List<Integer> defaultMajors) {
        this.http = Objects.requireNonNull(http, "http");
        this.baseUrl = CatalogSupport.normalizeBaseUrl(baseUrl);
        this.majors = majors == null || majors.isEmpty()
                ? List.copyOf(defaultMajors)
                : List.copyOf(majors);
    }

    protected abstract String distribution();

    protected abstract String displayName();

    protected abstract String vendor();

    protected abstract String website();

    protected abstract List<String> aliases();

    protected abstract String aliasDirectory();

    protected abstract String filename(int major, String os, String arch, String archive);

    protected abstract Pattern versionPattern();

    protected abstract String mapOs(String os);

    protected abstract String mapArch(String arch);

    protected abstract String unavailableMessage(int major);

    protected abstract JdkDetail toDetail(Resolved item);

    @Override
    public final List<JdkPackage> search(SearchOptions options) throws IOException {
        SearchOptions filters = options == null ? SearchOptions.defaults() : options;
        if (!CatalogSupport.supports(filters.distro(), distribution())) {
            return List.of();
        }
        Platform platform = Platform.current();
        String os = CatalogSupport.firstNonBlank(filters.os(), platform.os());
        String arch = CatalogSupport.firstNonBlank(filters.arch(), platform.arch());
        String archive = CatalogSupport.firstNonBlank(filters.archive(), platform.archive());
        String vendorOs = mapOs(os);
        String vendorArch = mapArch(arch);
        if (vendorOs == null || vendorArch == null) {
            return List.of();
        }

        String version = filters.version() == null ? "" : filters.version();
        int requestedMajor = JavaVersion.parse(version).major();
        List<Resolved> items;
        if (requestedMajor > 0) {
            items = resolve(requestedMajor, vendorOs, vendorArch, archive, true)
                    .map(List::of)
                    .orElse(List.of());
        } else {
            items = AliasCatalogSupport.resolveAll(
                    majors,
                    RESOLVE_TIMEOUT,
                    major -> resolve(major, vendorOs, vendorArch, archive, false));
        }

        List<JdkPackage> out = new ArrayList<>();
        for (Resolved item : items) {
            if (!version.isEmpty()
                    && !JavaVersion.parse(item.version()).matches(version)) {
                continue;
            }
            out.add(toPackage(item, os, arch, archive));
        }
        return out;
    }

    @Override
    public final JdkDetail detail(String id) throws IOException {
        String[] parts = id == null ? new String[0] : id.split(":", 6);
        if (parts.length != 6 || !distribution().equals(parts[0])) {
            throw new IllegalArgumentException(
                    "not a " + displayName() + " package id: " + id);
        }
        Resolved cached = resolved.get(id);
        if (cached == null) {
            int major = Integer.parseInt(parts[1]);
            cached = resolve(major, parts[2], parts[3], parts[4], false)
                    .orElseThrow(() -> new FetchException(
                            unavailableMessage(major), false));
        }
        return toDetail(cached);
    }

    @Override
    public final List<Distribution> distributions() {
        return List.of(new Distribution(
                displayName(),
                distribution(),
                vendor(),
                website(),
                true,
                true,
                true,
                false,
                aliases()));
    }

    protected final String baseUrl() {
        return baseUrl;
    }

    /** Optional checksum endpoint that mirrors the permanent alias. */
    protected String checksumUri(String filename) {
        return null;
    }

    private Optional<Resolved> resolve(
            int major, String os, String arch, String archive, boolean failOnError)
            throws IOException {
        String filename = filename(major, os, arch, archive);
        URI alias = URI.create(baseUrl + aliasDirectory() + filename);
        try {
            HttpFetcher.HeadResult head = http.head(alias);
            String finalName = CatalogSupport.lastSegment(head.uri());
            Matcher matcher = versionPattern().matcher(finalName);
            if (!matcher.find()) {
                return Optional.empty();
            }
            return Optional.of(new Resolved(
                    major,
                    matcher.group(1),
                    finalName,
                    head.uri().toString(),
                    checksumUri(filename),
                    head.contentLength()));
        } catch (FetchException e) {
            if (failOnError && !CatalogSupport.isNotFound(e)) {
                throw e;
            }
            return Optional.empty();
        } catch (IOException e) {
            if (failOnError) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private JdkPackage toPackage(Resolved item, String os, String arch, String archive) {
        String id = distribution() + ":" + item.major() + ":" + os + ":" + arch + ":"
                + archive + ":" + item.version();
        resolved.put(id, item);
        return new JdkPackage(
                id,
                distribution(),
                item.major(),
                item.version(),
                "ga",
                CatalogSupport.ltsTerm(item.major()),
                "jdk",
                archive,
                os,
                null,
                arch,
                item.filename(),
                item.size(),
                new JdkLinks(null, item.downloadUri()));
    }

    protected record Resolved(
            int major,
            String version,
            String filename,
            String downloadUri,
            String checksumUri,
            long size) {
    }
}
