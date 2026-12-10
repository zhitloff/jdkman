package dev.jdkman.doctor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import dev.jdkman.VersionInfo;
import dev.jdkman.domain.Platform;
import dev.jdkman.domain.ToolRegistry;
import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.PathList;
import dev.jdkman.env.Shell;
import dev.jdkman.env.ShellIntegration;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.store.Config;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;

/** Collects the data shown by the Doctor tab. */
public final class DoctorService {

    private final Paths paths;
    private final ConfigStore configs;
    private final JdkStore jdks;
    private final ToolStore tools;
    private final GlobalEnv globalEnv;
    private final ToolEnv toolEnv;
    private final ShellIntegration shells;
    private final Map<String, String> environment;
    private final Platform platform;

    public DoctorService(
            Paths paths,
            ConfigStore configs,
            JdkStore jdks,
            ToolStore tools,
            GlobalEnv globalEnv,
            ToolEnv toolEnv,
            ShellIntegration shells,
            Map<String, String> environment) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.configs = Objects.requireNonNull(configs, "configs");
        this.jdks = Objects.requireNonNull(jdks, "jdks");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.globalEnv = Objects.requireNonNull(globalEnv, "globalEnv");
        this.toolEnv = Objects.requireNonNull(toolEnv, "toolEnv");
        this.shells = Objects.requireNonNull(shells, "shells");
        this.environment = environment == null ? Map.of() : Map.copyOf(environment);
        this.platform = Platform.current();
    }

    public DoctorReport report() throws IOException {
        Config config = configs.load();
        GlobalEnv.Status global = globalEnv.inspect();
        Map<String, ToolEnv.ToolStatus> toolStatuses = new LinkedHashMap<>();
        for (String toolId : ToolRegistry.names()) {
            toolStatuses.put(toolId, toolEnv.inspect(toolId));
        }

        List<InstalledJdk> installed = jdks.list();
        Shell shell = shells.detect();
        boolean shellActive = notBlank(environment.get("JDKMAN_SHELL"));
        String shellLabel = shell.name().toLowerCase()
                + (shellActive ? " (active)" : " (not integrated)");
        String externalJava = findOnPath("java");
        String externalJavaHome = environment.getOrDefault("JAVA_HOME", "");

        List<String> warnings = new ArrayList<>();
        if (!shellActive) {
            warnings.add("shell integration is not active; run 'env init' to install it");
        }
        if (notBlank(config.defaultJdk()) && jdks.byId(config.defaultJdk()).isEmpty()) {
            warnings.add("default JDK " + config.defaultJdk() + " is not installed");
        }
        if (global.enabled() && !global.linkExists()) {
            warnings.add("the current JDK link is missing; re-apply the default");
        }
        if (notBlank(externalJavaHome) && !isUnder(externalJavaHome)) {
            warnings.add("external JAVA_HOME is set; jdkman does not use it");
        }
        if (notBlank(externalJava) && !isUnder(externalJava)) {
            warnings.add("an external java is on PATH; jdkman does not use it");
        }

        for (String toolId : ToolRegistry.names()) {
            String defaultVersion = config.tools().get(toolId);
            if (notBlank(defaultVersion) && tools.find(toolId, defaultVersion).isEmpty()) {
                warnings.add("default " + toolId + " " + defaultVersion + " is not installed");
            }
            ToolEnv.ToolStatus status = toolStatuses.get(toolId);
            if (status != null && status.enabled() && !status.linkExists()) {
                warnings.add("the current-" + toolId + " link is missing; re-apply the default");
            }
        }

        return new DoctorReport(
                paths.home().toString(),
                VersionInfo.version(),
                VersionInfo.runtimeVersion(),
                shellLabel,
                config.defaultJdk(),
                config.tools(),
                global,
                toolStatuses,
                installed.size(),
                externalJavaHome,
                externalJava,
                warnings);
    }

    private String findOnPath(String executable) {
        String name = platform.isWindows() ? executable + ".exe" : executable;
        PathList pathList = new PathList(platform.isWindows());
        for (String directory : pathList.split(environment.getOrDefault("PATH", ""))) {
            try {
                Path candidate = Path.of(directory).resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toString();
                }
            } catch (InvalidPathException ignored) {
                // Ignore malformed PATH entries.
            }
        }
        return "";
    }

    private boolean isUnder(String value) {
        try {
            return paths.isUnder(Path.of(value));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
