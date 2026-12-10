package dev.jdkman.service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import dev.jdkman.domain.Platform;
import dev.jdkman.domain.ToolRegistry;
import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.PathList;
import dev.jdkman.env.Shell;
import dev.jdkman.env.ShellIntegration;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.install.InstallException;
import dev.jdkman.store.InstalledJdk;
import dev.jdkman.store.InstalledTool;
import dev.jdkman.store.Paths;

/**
 * Coordinates the global JDK/tool defaults, their {@code current} links and the
 * shell integration. Keeps {@link ManagerService} focused on catalog and
 * installation operations.
 */
public final class EnvironmentService {

    private final Paths paths;
    private final GlobalEnv globalEnv;
    private final ToolEnv toolEnv;
    private final ShellIntegration shells;
    private final PathList pathList;
    private final Platform platform;

    public EnvironmentService(
            Paths paths,
            GlobalEnv globalEnv,
            ToolEnv toolEnv,
            ShellIntegration shells,
            PathList pathList,
            Platform platform) {
        this.paths = paths;
        this.globalEnv = globalEnv;
        this.toolEnv = toolEnv;
        this.shells = shells;
        this.pathList = pathList;
        this.platform = platform;
    }

    public Platform platform() {
        return platform;
    }

    // --- Global defaults --------------------------------------------------

    public void enableJdk(InstalledJdk jdk) throws IOException {
        globalEnv.enable(jdk);
    }

    public void disableJdk() throws IOException {
        globalEnv.disable();
    }

    public boolean isJdkLinked(InstalledJdk jdk) throws IOException {
        GlobalEnv.Status status = globalEnv.inspect();
        return status.linkExists()
                && pathList.samePath(status.linkTarget(), jdk.path().toString());
    }

    public void enableTool(String toolId, String version, Path home) throws IOException {
        toolEnv.enable(toolId, version, home);
    }

    public void disableTool(String toolId) throws IOException {
        toolEnv.disable(toolId);
    }

    public boolean isToolLinked(String toolId, InstalledTool tool) throws IOException {
        ToolEnv.ToolStatus status = toolEnv.inspect(toolId);
        return status.linkExists()
                && pathList.samePath(status.linkTarget(), tool.path().toString());
    }

    public EnvSnapshot snapshot() throws IOException {
        GlobalEnv.Status global = globalEnv.inspect();
        Map<String, ToolEnv.ToolStatus> toolStatuses = new LinkedHashMap<>();
        for (String toolId : ToolRegistry.names()) {
            toolStatuses.put(toolId, toolEnv.inspect(toolId));
        }
        Shell shell = shells.detect();
        return new EnvSnapshot(
                paths.home(),
                shell,
                shells.activateFile(shell),
                global,
                toolStatuses);
    }

    // --- Shell integration ------------------------------------------------

    public Shell detectShell() {
        return shells.detect();
    }

    public Path writeActivation(Shell shell) throws IOException {
        Shell selected = shell == null ? shells.detect() : shell;
        shells.writeActivate(selected);
        return shells.activateFile(selected);
    }

    public void writeEnvScripts() throws IOException {
        shells.writeEnvScripts();
    }

    public Path defaultProfile(Shell shell) {
        return shells.defaultProfile(shell == null ? shells.detect() : shell).orElse(null);
    }

    public Path installIntoProfile(Shell shell, Path profile) throws IOException {
        Shell selected = shell == null ? shells.detect() : shell;
        Path target = profile != null ? profile : defaultProfile(selected);
        if (target == null) {
            throw new InstallException("cannot determine a profile file for " + selected);
        }
        shells.installIntoProfile(selected, target);
        return target;
    }

    public void uninstallFromProfile(Shell shell, Path profile) throws IOException {
        Shell selected = shell == null ? shells.detect() : shell;
        Path target = profile != null ? profile : defaultProfile(selected);
        if (target == null) {
            return;
        }
        shells.uninstallFromProfile(selected, target);
    }

    public boolean profileHasBlock(Shell shell, Path profile) throws IOException {
        Shell selected = shell == null ? shells.detect() : shell;
        Path target = profile != null ? profile : defaultProfile(selected);
        return target != null && shells.profileHasBlock(selected, target);
    }

    public record EnvSnapshot(
            Path home,
            Shell shell,
            Path activateFile,
            GlobalEnv.Status jdk,
            Map<String, ToolEnv.ToolStatus> tools) {
    }
}
