package dev.jdkman.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.JdkDetail;
import dev.jdkman.catalog.JdkPackage;
import dev.jdkman.catalog.SearchOptions;
import dev.jdkman.domain.JavaVersion;
import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.ChecksumSpec;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.ProgressEvent;
import dev.jdkman.fetch.ProgressListener;
import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

/** Resolves, downloads, verifies and unpacks JDK archives. */
public final class JdkInstaller {

    private static final Pattern BAD_DISTRO = Pattern.compile("[^a-z0-9_.-]+");
    private static final Pattern BAD_VERSION = Pattern.compile("[^0-9A-Za-z._+-]+");

    private final Paths paths;
    private final JdkCatalog catalog;
    private final Downloader downloader;
    private final ArchiveExtractor extractor;
    private final JsonFiles json;
    private final Clock clock;
    private final ChecksumResolver checksumResolver;

    public JdkInstaller(
            Paths paths,
            JdkCatalog catalog,
            Downloader downloader,
            ArchiveExtractor extractor,
            JsonFiles json,
            Clock clock,
            ChecksumResolver checksumResolver) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.downloader = Objects.requireNonNull(downloader, "downloader");
        this.extractor = Objects.requireNonNull(extractor, "extractor");
        this.json = Objects.requireNonNull(json, "json");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.checksumResolver = Objects.requireNonNull(checksumResolver, "checksumResolver");
    }

    public JdkPlan plan(InstallRequest request) throws IOException {
        InstallRequest req = request == null ? new InstallRequest(null, "", false, null) : request;
        SearchOptions options = new SearchOptions(
                req.distro(), req.version(), req.ea(), req.arch(), null, null, null, false);
        List<JdkPackage> packages = catalog.search(options);

        if (packages.isEmpty()
                && !req.version().isEmpty()
                && JavaVersion.parse(req.version()).nums().size() > 1) {
            String major = String.valueOf(JavaVersion.parse(req.version()).major());
            List<JdkPackage> all = catalog.search(new SearchOptions(
                    req.distro(), major, req.ea(), req.arch(), null, null, null, false));
            packages = all.stream()
                    .filter(item -> JavaVersion.parse(item.javaVersion()).matches(req.version()))
                    .toList();
        }

        if (packages.isEmpty()) {
            throw new InstallException("no JDK matches " + describe(req));
        }

        JdkPackage best = packages.stream()
                .max(Comparator.comparing(item -> JavaVersion.parse(item.javaVersion())))
                .orElseThrow();
        return plan(best);
    }

    /**
     * Plans the install of an already selected package. Unlike
     * {@link #plan(InstallRequest)} this does not search the catalog again, so
     * installing does not depend on a second network round-trip.
     */
    public JdkPlan plan(JdkPackage selected) throws IOException {
        if (selected == null) {
            throw new InstallException("no JDK package selected");
        }
        JdkDetail detail = catalog.detail(selected.id());

        String filename = firstNonBlank(detail.filename(), selected.filename());
        String archiveName = InstallSupport.baseName(filename, null);
        if (archiveName == null) {
            throw new InstallException("vendor returned an invalid archive name");
        }

        String id = makeId(selected.distribution(), selected.javaVersion());
        Path destination = paths.jdks().resolve(id);
        Path archive = paths.downloads().resolve(archiveName);
        return new JdkPlan(
                selected,
                detail,
                id,
                destination,
                archive,
                archiveName,
                selected.sizeOrZero(),
                Files.isRegularFile(archive),
                JdkHomeFinder.isJdkHome(destination));
    }

    public InstalledJdk execute(
            JdkPlan plan,
            boolean force,
            CancellationToken token,
            ProgressListener listener) throws IOException {
        Objects.requireNonNull(plan, "plan");
        paths.ensure();

        Path destination = plan.destination().toAbsolutePath().normalize();
        Path archive = plan.archive().toAbsolutePath().normalize();
        InstallSupport.requireUnder(paths.jdks(), destination, "JDK destination");
        InstallSupport.requireUnder(paths.downloads(), archive, "archive");

        if (plan.installed() && !force) {
            throw new InstallException(plan.id()
                    + " is already installed (use --force to reinstall)");
        }
        if (!plan.installed() && Files.exists(destination) && !force) {
            throw new InstallException(destination + " already exists");
        }

        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        ChecksumSpec checksum = checksumResolver.resolve(
                plan.detail().checksum(),
                plan.detail().checksumType(),
                plan.detail().checksumUri());

        Files.createDirectories(paths.downloads());
        InstallSupport.ensureArchive(
                archive,
                checksum,
                plan.detail().directDownloadUri(),
                plan.expectedSize(),
                downloader,
                token,
                progress);

        Path temp = Files.createTempDirectory(paths.jdks(), ".extract-");
        try {
            progress.onProgress(new ProgressEvent("extract", 0, 0, plan.filename()));
            extractor.extract(archive, temp);
            Path home = JdkHomeFinder.find(temp);

            if (Files.exists(destination)) {
                if (!force) {
                    throw new InstallException(destination + " already exists");
                }
                InstallSupport.deleteRecursively(destination);
            }
            InstallSupport.moveIntoPlace(home, destination);

            InstalledJdk installed = new InstalledJdk(
                    plan.id(),
                    plan.pkg().distribution(),
                    plan.pkg().javaVersion(),
                    checksumResolver.checksumId(checksum),
                    plan.detail().directDownloadUri(),
                    clock.instant(),
                    destination);
            json.writeAtomic(destination.resolve(JdkStore.META_FILE), installed);
            progress.onProgress(new ProgressEvent("done", 1, 1, plan.id()));
            return installed;
        } finally {
            InstallSupport.deleteRecursively(temp);
        }
    }

    /** Builds "temurin-21.0.13.1+2" from the vendor and Java version. */
    public static String makeId(String distro, String version) {
        String vendor = distro == null ? "" : distro.trim().toLowerCase(Locale.ROOT);
        vendor = BAD_DISTRO.matcher(vendor.replace(' ', '_')).replaceAll("_");

        String javaVersion = version == null ? "" : version.trim().replace(" ", "");
        javaVersion = BAD_VERSION.matcher(javaVersion).replaceAll("_");
        return vendor + "-" + javaVersion;
    }

    private static String describe(InstallRequest request) {
        List<String> parts = new ArrayList<>();
        if (request.distro() != null) {
            parts.add(request.distro());
        }
        if (!request.version().isEmpty()) {
            parts.add(request.version());
        }
        if (request.arch() != null) {
            parts.add(request.arch());
        }
        return parts.isEmpty() ? "any JDK" : String.join(" ", parts);
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second != null && !second.isBlank() ? second : null;
    }
}
