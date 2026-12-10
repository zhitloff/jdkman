package dev.jdkman.catalog;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import tools.jackson.core.type.TypeReference;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.domain.JavaVersion;
import dev.jdkman.domain.Platform;
import dev.jdkman.fetch.HttpFetcher;

/** Azul Zulu builds through the official Azul Metadata API. */
public final class ZuluJdkCatalog implements JdkCatalog {

    public static final String DISTRIBUTION = "zulu";

    private static final String API = "/zulu/packages";
    private static final int METADATA_LIMIT = 32 * 1024 * 1024;
    private static final int PAGE_SIZE = 1000;
    private static final int MAX_PAGES = 5;

    private final HttpFetcher http;
    private final String baseUrl;
    private final Map<String, JdkDetail> details = new ConcurrentHashMap<>();

    public ZuluJdkCatalog(HttpFetcher http, CatalogProperties properties) {
        this(http, "https://api.azul.com/metadata/v1");
    }

    public ZuluJdkCatalog(HttpFetcher http, String baseUrl) {
        this.http = Objects.requireNonNull(http, "http");
        this.baseUrl = CatalogSupport.normalizeBaseUrl(baseUrl);
    }

    public ZuluJdkCatalog(HttpFetcher http, CatalogProperties properties, String baseUrl) {
        this(http, baseUrl);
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
        String zuluOs = zuluOs(os);
        String zuluArch = zuluArch(arch);
        if (zuluOs == null || zuluArch == null) {
            return List.of();
        }

        String version = filters.version() == null ? "" : filters.version();
        boolean wantEa = filters.ea() || JavaVersion.parse(version).ea();
        Map<String, ZuluPackage> unique = new LinkedHashMap<>();
        try {
            collect(unique, filters, version, false, "ga", zuluOs, zuluArch, archive);
        } catch (IOException e) {
            if (!wantEa) {
                throw e;
            }
        }
        if (wantEa) {
            try {
                collect(unique, filters, version, true, "ea", zuluOs, zuluArch, archive);
            } catch (IOException ignored) {
                // Early-access builds are optional; keep the GA results.
            }
        }

        List<JdkPackage> out = new ArrayList<>(unique.size());
        for (ZuluPackage item : unique.values()) {
            JdkPackage pkg = toPackage(item, os, arch, archive);
            if (pkg == null) {
                continue;
            }
            if (!version.isEmpty() && !JavaVersion.parse(pkg.javaVersion()).matches(version)) {
                continue;
            }
            out.add(pkg);
        }
        return out;
    }

    @Override
    public JdkDetail detail(String id) throws IOException {
        JdkDetail cached = id == null ? null : details.get(id);
        if (cached != null) {
            return cached;
        }
        String uuid = id == null ? "" : id.replaceFirst("^zulu:", "");
        if (uuid.isBlank()) {
            throw new IllegalArgumentException("not a Zulu package id: " + id);
        }
        URI uri = URI.create(baseUrl + API + "/" + CatalogSupport.encodePath(uuid));
        ZuluPackage item = http.getJson(uri, ZuluPackage.class, METADATA_LIMIT);
        JdkDetail detail = new JdkDetail(
                item.name(),
                item.downloadUrl(),
                item.sha256(),
                CatalogSupport.notBlank(item.sha256()) ? "sha256" : null,
                null,
                null);
        details.put(id, detail);
        return detail;
    }

    @Override
    public List<Distribution> distributions() {
        return List.of(new Distribution(
                "Zulu",
                DISTRIBUTION,
                "azul",
                "https://www.azul.com/downloads/",
                true,
                true,
                true,
                false,
                List.of("azul", "zulu")));
    }

    private void collect(
            Map<String, ZuluPackage> out,
            SearchOptions filters,
            String version,
            boolean ea,
            String releaseStatus,
            String os,
            String arch,
            String archive) throws IOException {
        for (int page = 1; page <= MAX_PAGES; page++) {
            Map<String, String> query = new LinkedHashMap<>();
            query.put("os", os);
            query.put("arch", arch);
            query.put("archive_type", archive);
            query.put("java_package_type", "jdk");
            query.put("javafx_bundled", "false");
            query.put("crac_supported", "false");
            query.put("release_status", releaseStatus);
            query.put("page", String.valueOf(page));
            query.put("page_size", String.valueOf(PAGE_SIZE));
            if (!filters.all()) {
                query.put("latest", "true");
            }
            if (!version.isEmpty()) {
                query.put("java_version", version);
            }
            String libc = filters.libc();
            if (libc != null && !libc.isBlank()) {
                query.put("lib_c_type", libc);
            } else if ("linux".equalsIgnoreCase(os)) {
                query.put("lib_c_type", "glibc");
            }

            URI uri = URI.create(baseUrl + API + "/?" + CatalogSupport.encode(query));
            List<ZuluPackage> batch = http.getJson(
                    uri, new TypeReference<List<ZuluPackage>>() {
                    }, METADATA_LIMIT);
            if (batch == null || batch.isEmpty()) {
                return;
            }
            for (ZuluPackage item : batch) {
                if (accept(item, ea)) {
                    out.putIfAbsent(String.valueOf(item.uuid()), item);
                }
            }
            if (batch.size() < PAGE_SIZE || !filters.all()) {
                return;
            }
        }
    }

    private static boolean accept(ZuluPackage item, boolean ea) {
        if (item == null || item.uuid() == null || item.name() == null
                || item.downloadUrl() == null) {
            return false;
        }
        String name = item.name().toLowerCase(Locale.ROOT);
        if (name.contains("-fx-") || name.contains("-crac-")) {
            return false;
        }
        if (item.product() != null && !"zulu".equalsIgnoreCase(item.product())) {
            return false;
        }
        if (item.packageType() != null && !"jdk".equalsIgnoreCase(item.packageType())) {
            return false;
        }
        if (Boolean.TRUE.equals(item.javafx()) || Boolean.TRUE.equals(item.crac())) {
            return false;
        }
        if (item.javaVersion() == null || item.javaVersion().isEmpty()) {
            return false;
        }
        String status = item.releaseStatus();
        if (!ea && status != null && !"ga".equalsIgnoreCase(status)) {
            return false;
        }
        return true;
    }

    private JdkPackage toPackage(ZuluPackage item, String os, String arch, String archive) {
        String javaVersion = joinVersion(item.javaVersion());
        int major = item.javaVersion().isEmpty() ? 0 : item.javaVersion().getFirst();
        String id = "zulu:" + item.uuid();
        return new JdkPackage(
                id,
                DISTRIBUTION,
                major,
                javaVersion,
                item.releaseStatus() == null ? "ga" : item.releaseStatus(),
                CatalogSupport.ltsTerm(major),
                "jdk",
                archive,
                os,
                null,
                arch,
                item.name(),
                item.size(),
                new JdkLinks(null, item.downloadUrl()));
    }

    private static String joinVersion(List<Integer> parts) {
        if (parts == null || parts.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (Integer part : parts) {
            if (out.length() > 0) {
                out.append('.');
            }
            out.append(part == null ? 0 : part);
        }
        return out.toString();
    }

    private static boolean supports(String distro) {
        return CatalogSupport.supports(distro, DISTRIBUTION);
    }

    private static String zuluOs(String os) {
        return switch (os == null ? "" : os.toLowerCase(Locale.ROOT)) {
            case "macos", "mac", "darwin" -> "macos";
            case "windows" -> "windows";
            case "linux" -> "linux";
            default -> null;
        };
    }

    private static String zuluArch(String arch) {
        return switch (arch == null ? "" : arch.toLowerCase(Locale.ROOT)) {
            case "x64", "amd64", "x86_64" -> "x64";
            case "aarch64", "arm64" -> "aarch64";
            case "x86", "i386", "i686" -> "x86";
            default -> null;
        };
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ZuluPackage(
            @JsonProperty("package_uuid") String uuid,
            @JsonProperty("name") String name,
            @JsonProperty("download_url") String downloadUrl,
            @JsonProperty("java_version") List<Integer> javaVersion,
            @JsonProperty("archive_type") String archiveType,
            @JsonProperty("release_status") String releaseStatus,
            @JsonProperty("product") String product,
            @JsonProperty("java_package_type") String packageType,
            @JsonProperty("javafx_bundled") Boolean javafx,
            @JsonProperty("crac_supported") Boolean crac,
            @JsonProperty("sha256_hash") String sha256,
            @JsonProperty("size") Long size,
            @JsonProperty("support_term") String supportTerm) {
    }
}
