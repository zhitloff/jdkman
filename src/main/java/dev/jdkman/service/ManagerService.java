package dev.jdkman.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import dev.jdkman.catalog.DistroCatalog;
import dev.jdkman.catalog.Distribution;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.JdkPackage;
import dev.jdkman.catalog.PackageFilters;
import dev.jdkman.catalog.SearchOptions;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.catalog.ToolVersions;
import dev.jdkman.domain.DistroAliases;
import dev.jdkman.domain.ToolRegistry;
import dev.jdkman.domain.VersionSpec;
import dev.jdkman.doctor.DoctorReport;
import dev.jdkman.doctor.DoctorService;
import dev.jdkman.env.Shell;
import dev.jdkman.fetch.CancellationToken;
import dev.jdkman.fetch.FetchException;
import dev.jdkman.fetch.ProgressListener;
import dev.jdkman.install.InstallException;
import dev.jdkman.install.InstallRequest;
import dev.jdkman.install.JdkInstaller;
import dev.jdkman.install.JdkPlan;
import dev.jdkman.install.ToolInstaller;
import dev.jdkman.install.ToolPlan;
import dev.jdkman.store.Config;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.InstalledTool;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;

/** Application-level operations behind the shell commands. */
@Service
public class ManagerService {

    private static final Logger LOG = LoggerFactory.getLogger(ManagerService.class);

    /** Vendors fetched in parallel by {@code jdk search --distro all}. */
    private static final int SEARCH_PARALLELISM = 6;

    private final Paths paths;
    private final ConfigStore configs;
    private final JdkStore jdks;
    private final ToolStore tools;
    private final JdkCatalog jdkCatalog;
    private final ToolCatalogRegistry toolCatalogs;
    private final JdkInstaller jdkInstaller;
    private final ToolInstaller toolInstaller;
    private final DoctorService doctorService;
    private final DistroCatalog distroCatalog;
    private final EnvironmentService environment;

    public ManagerService(
            Paths paths,
            ConfigStore configs,
            JdkStore jdks,
            ToolStore tools,
            JdkCatalog jdkCatalog,
            ToolCatalogRegistry toolCatalogs,
            JdkInstaller jdkInstaller,
            ToolInstaller toolInstaller,
            DoctorService doctorService,
            DistroCatalog distroCatalog,
            EnvironmentService environment) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.configs = Objects.requireNonNull(configs, "configs");
        this.jdks = Objects.requireNonNull(jdks, "jdks");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.jdkCatalog = Objects.requireNonNull(jdkCatalog, "jdkCatalog");
        this.toolCatalogs = Objects.requireNonNull(toolCatalogs, "toolCatalogs");
        this.jdkInstaller = Objects.requireNonNull(jdkInstaller, "jdkInstaller");
        this.toolInstaller = Objects.requireNonNull(toolInstaller, "toolInstaller");
        this.doctorService = Objects.requireNonNull(doctorService, "doctorService");
        this.distroCatalog = Objects.requireNonNull(distroCatalog, "distroCatalog");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    // --- JDKs -------------------------------------------------------------

    public Paths paths() {
        return paths;
    }

    public Config config() {
        return configs.load();
    }

    public List<InstalledJdk> installedJdks() {
        return jdks.list();
    }

    public JdkSearchResult searchJdks(
            String query, String distro, boolean ea, boolean all, boolean refresh) throws IOException {
        if (refresh) {
            jdkCatalog.invalidate();
        }
        VersionSpec spec = VersionSpec.parse(query);
        String selected = spec.hasDistro() ? spec.distro() : distro;
        if (isAllDistros(selected)) {
            return searchAllDistros(spec.version(), ea, all, refresh);
        }
        SearchOptions options = new SearchOptions(
                selected,
                spec.version(),
                ea,
                environment.platform().arch(),
                null,
                null,
                null,
                all);
        List<JdkPackage> packages = jdkCatalog.search(options);
        if (!all) {
            packages = PackageFilters.latestPerMajor(packages);
        }
        return JdkSearchResult.of(DistroAliases.apiValue(selected).isEmpty()
                ? PackageFilters.sortByDistribution(packages)
                : PackageFilters.sort(packages));
    }

    /** Searches every configured vendor: {@code jdk search --distro all}. */
    private JdkSearchResult searchAllDistros(
            String version, boolean ea, boolean all, boolean refresh) throws IOException {
        List<Distribution> vendors = distroCatalog.list(refresh);
        if (vendors.isEmpty()) {
            return JdkSearchResult.of(List.of());
        }
        String arch = environment.platform().arch();
        List<JdkPackage> merged = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        IOException lastError = null;
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.min(SEARCH_PARALLELISM, vendors.size()));
        try {
            ExecutorCompletionService<List<JdkPackage>> completion =
                    new ExecutorCompletionService<>(pool);
            Map<Future<List<JdkPackage>>, String> pending = new LinkedHashMap<>();
            for (Distribution vendor : vendors) {
                String vendorName = vendor.apiParameter();
                pending.put(completion.submit(() -> jdkCatalog.search(new SearchOptions(
                        vendorName, version, ea, arch, null, null, null, all))), vendorName);
            }
            while (!pending.isEmpty()) {
                Future<List<JdkPackage>> future;
                try {
                    future = completion.take();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                }
                String vendorName = pending.remove(future);
                try {
                    merged.addAll(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new FetchException("catalog request interrupted", e, false);
                } catch (ExecutionException e) {
                    IOException failure = unwrap(e);
                    LOG.warn("Vendor {} search failed: {}", vendorName, failure.getMessage());
                    failed.add(vendorName);
                    lastError = failure;
                }
            }
        } finally {
            pool.shutdownNow();
        }
        if (merged.isEmpty() && lastError != null) {
            throw lastError;
        }
        List<JdkPackage> packages = all ? merged : PackageFilters.latestPerMajor(merged);
        return new JdkSearchResult(PackageFilters.sortByDistribution(packages), failed);
    }

    private static boolean isAllDistros(String distro) {
        return DistroAliases.isAll(distro);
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

    public List<Distribution> distributions(boolean refresh) throws IOException {
        return distroCatalog.list(refresh);
    }

    public InstalledJdk installJdk(
            String spec, boolean ea, boolean force, ProgressListener listener) throws IOException {
        VersionSpec version = VersionSpec.parse(spec);
        JdkPlan plan = jdkInstaller.plan(new InstallRequest(
                version.distro(), version.version(), ea, environment.platform().arch()));
        return jdkInstaller.execute(plan, force, new CancellationToken(), listener);
    }

    public void uninstallJdk(String id) throws IOException {
        InstalledJdk jdk = jdks.byId(id)
                .orElseThrow(() -> new InstallException("JDK " + id + " is not installed"));
        Config config = configs.load();
        if (jdk.id().equalsIgnoreCase(config.defaultJdk())) {
            configs.save(config.withoutDefault());
        }
        if (environment.isJdkLinked(jdk)) {
            environment.disableJdk();
        }
        jdks.delete(jdk.id());
    }

    public void setDefaultJdk(String id) throws IOException {
        InstalledJdk jdk = jdks.byId(id)
                .orElseThrow(() -> new InstallException("JDK " + id + " is not installed"));
        configs.save(configs.load().withDefault(jdk.id()));
        environment.enableJdk(jdk);
    }

    public void clearDefaultJdk() throws IOException {
        environment.disableJdk();
        configs.save(configs.load().withoutDefault());
    }

    // --- Maven and Gradle -------------------------------------------------

    public List<InstalledTool> installedTools(String toolId) {
        return tools.list(toolId);
    }

    public List<String> toolIds() {
        return ToolRegistry.names();
    }

    public List<ToolVersion> availableToolVersions(String toolId) throws IOException {
        return ToolVersions.sort(toolCatalogs.catalog(toolId));
    }

    public InstalledTool installTool(
            String toolId, String version, boolean force, ProgressListener listener)
            throws IOException {
        ToolPlan plan = toolInstaller.plan(toolId, version);
        return toolInstaller.execute(plan, force, new CancellationToken(), listener);
    }

    public void uninstallTool(String toolId, String version) throws IOException {
        InstalledTool tool = tools.find(toolId, version)
                .orElseThrow(() -> new InstallException(toolId + " " + version + " is not installed"));
        Config config = configs.load();
        if (tool.version().equalsIgnoreCase(config.tools().get(toolId))) {
            configs.save(config.withoutTool(toolId));
        }
        if (environment.isToolLinked(toolId, tool)) {
            environment.disableTool(toolId);
        }
        tools.delete(toolId, tool.version());
    }

    public void setDefaultTool(String toolId, String version) throws IOException {
        InstalledTool tool = tools.find(toolId, version)
                .orElseThrow(() -> new InstallException(toolId + " " + version + " is not installed"));
        configs.save(configs.load().withTool(toolId, tool.version()));
        environment.enableTool(toolId, tool.version(), tool.path());
    }

    public void clearDefaultTool(String toolId) throws IOException {
        environment.disableTool(toolId);
        configs.save(configs.load().withoutTool(toolId));
    }

    // --- Environment ------------------------------------------------------

    public EnvironmentService.EnvSnapshot envStatus() throws IOException {
        return environment.snapshot();
    }

    public Shell detectedShell() {
        return environment.detectShell();
    }

    public Path writeActivation(Shell shell) throws IOException {
        return environment.writeActivation(shell);
    }

    public void writeEnvScripts() throws IOException {
        environment.writeEnvScripts();
    }

    public Path defaultProfile(Shell shell) {
        return environment.defaultProfile(shell);
    }

    public Path installShellIntegration(Shell shell, Path profile) throws IOException {
        return environment.installIntoProfile(shell, profile);
    }

    public void uninstallShellIntegration(Shell shell, Path profile) throws IOException {
        environment.uninstallFromProfile(shell, profile);
    }

    public boolean profileHasBlock(Shell shell, Path profile) throws IOException {
        return environment.profileHasBlock(shell, profile);
    }

    public DoctorReport doctorReport() throws IOException {
        return doctorService.report();
    }
}
