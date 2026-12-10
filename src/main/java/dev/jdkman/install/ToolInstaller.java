package dev.jdkman.install;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.domain.Tool;
import dev.jdkman.domain.ToolRegistry;
import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.ChecksumSpec;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.ProgressEvent;
import dev.jdkman.fetch.ProgressListener;
import dev.jdkman.store.InstalledTool;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;

/** Resolves, downloads, verifies and unpacks Maven/Gradle archives. */
public final class ToolInstaller {

    private final Paths paths;
    private final ToolCatalogRegistry catalogs;
    private final Downloader downloader;
    private final ArchiveExtractor extractor;
    private final JsonFiles json;
    private final Clock clock;
    private final ChecksumResolver checksumResolver;

    public ToolInstaller(
            Paths paths,
            ToolCatalogRegistry catalogs,
            Downloader downloader,
            ArchiveExtractor extractor,
            JsonFiles json,
            Clock clock,
            ChecksumResolver checksumResolver) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.catalogs = Objects.requireNonNull(catalogs, "catalogs");
        this.downloader = Objects.requireNonNull(downloader, "downloader");
        this.extractor = Objects.requireNonNull(extractor, "extractor");
        this.json = Objects.requireNonNull(json, "json");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.checksumResolver = Objects.requireNonNull(checksumResolver, "checksumResolver");
    }

    public ToolPlan plan(String toolId, String spec) throws IOException {
        Tool tool = ToolRegistry.lookup(toolId)
                .orElseThrow(() -> new InstallException("unknown build tool: " + toolId));
        ToolVersion version = catalogs.resolve(tool.id(), spec)
                .orElseThrow(() -> new InstallException(
                        "no " + tool.name() + " version matches " + spec));

        if (version.downloadUrl() == null || version.downloadUrl().isBlank()) {
            throw new InstallException(tool.name() + " " + version.version() + " has no download URL");
        }
        InstallSupport.requireSingleSegment(version.version(), "version");

        String filename = InstallSupport.baseName(
                version.filename(),
                filenameFromUrl(version.downloadUrl(), tool.id(), version.version()));
        Path destination = paths.toolDir(tool.id()).resolve(version.version());
        Path archive = paths.downloads().resolve(filename);

        return new ToolPlan(
                tool,
                version,
                destination,
                archive,
                filename,
                Files.isRegularFile(archive),
                ToolHomeFinder.isHome(destination, tool));
    }

    public InstalledTool execute(
            ToolPlan plan,
            boolean force,
            CancellationToken token,
            ProgressListener listener) throws IOException {
        Objects.requireNonNull(plan, "plan");
        paths.ensure();

        Path destination = plan.destination().toAbsolutePath().normalize();
        Path archive = plan.archive().toAbsolutePath().normalize();
        Path toolRoot = paths.toolDir(plan.tool().id());
        InstallSupport.requireUnder(toolRoot, destination, "tool destination");
        InstallSupport.requireUnder(paths.downloads(), archive, "archive");

        if (plan.installed() && !force) {
            throw new InstallException(plan.tool().name() + " " + plan.version().version()
                    + " is already installed (use --force to reinstall)");
        }
        if (!plan.installed() && Files.exists(destination) && !force) {
            throw new InstallException(destination + " already exists");
        }

        ProgressListener progress = listener == null ? ProgressListener.NOOP : listener;
        ChecksumSpec checksum = checksumResolver.resolve(
                plan.version().checksum(),
                plan.version().checksumType(),
                plan.version().checksumUrl());

        Files.createDirectories(paths.downloads());
        Files.createDirectories(toolRoot);
        InstallSupport.ensureArchive(
                archive,
                checksum,
                plan.version().downloadUrl(),
                0,
                downloader,
                token,
                progress);

        Path temp = Files.createTempDirectory(toolRoot, ".extract-");
        try {
            progress.onProgress(new ProgressEvent("extract", 0, 0, plan.filename()));
            extractor.extract(archive, temp);
            Path home = ToolHomeFinder.find(temp, plan.tool());

            if (Files.exists(destination)) {
                if (!force) {
                    throw new InstallException(destination + " already exists");
                }
                InstallSupport.deleteRecursively(destination);
            }
            InstallSupport.moveIntoPlace(home, destination);

            InstalledTool installed = new InstalledTool(
                    plan.tool().id(),
                    plan.version().version(),
                    plan.version().version(),
                    plan.version().downloadUrl(),
                    checksumResolver.checksumId(checksum),
                    clock.instant(),
                    destination);
            json.writeAtomic(destination.resolve(ToolStore.META_FILE), installed);
            progress.onProgress(new ProgressEvent("done", 1, 1, plan.version().version()));
            return installed;
        } finally {
            InstallSupport.deleteRecursively(temp);
        }
    }

    private static String filenameFromUrl(String url, String toolId, String version) {
        try {
            String path = URI.create(url).getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < path.length()) {
                    return path.substring(slash + 1);
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Fall back to the conventional name below.
        }
        return toolId + "-" + version + "-bin.zip";
    }
}
