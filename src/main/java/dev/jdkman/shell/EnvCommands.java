package dev.jdkman.shell;

import java.io.IOException;
import java.nio.file.Path;

import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.CommandGroup;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.Shell;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.service.EnvironmentService;
import dev.jdkman.service.ManagerService;
import dev.jdkman.store.Config;

/** Commands that inspect and install the shell/JAVA_HOME integration. */
@Component
@CommandGroup(name = "Environment commands", prefix = "env")
public class EnvCommands {

    private final ManagerService manager;

    public EnvCommands(ManagerService manager) {
        this.manager = manager;
    }

    @Command(name = "status", description = "Show the current JDK, Maven and Gradle environment")
    public String status() throws IOException {
        EnvironmentService.EnvSnapshot snapshot = manager.envStatus();
        Config config = manager.config();
        GlobalEnv.Status jdk = snapshot.jdk();

        StringBuilder out = new StringBuilder();
        out.append("Data home:   ").append(snapshot.home()).append('\n');
        out.append("Shell:       ").append(snapshot.shell().name().toLowerCase()).append('\n');
        out.append("JDK default: ").append(Tables.dash(config.defaultJdk()));
        out.append(jdk.enabled() ? " (global)" : " (not enabled)").append('\n');
        if (jdk.linkExists()) {
            out.append("  current:   ").append(jdk.linkTarget()).append('\n');
        } else if (jdk.enabled()) {
            out.append("  current:   missing\n");
        }
        if (jdk.javaHomeSet()) {
            out.append("  JAVA_HOME: ").append(jdk.javaHome()).append('\n');
        }
        for (String toolId : manager.toolIds()) {
            ToolEnv.ToolStatus status = snapshot.tools().get(toolId);
            String value = Tables.dash(config.tools().get(toolId));
            out.append(capitalize(toolId)).append(":       ").append(value);
            if (status != null && status.enabled()) {
                out.append(" (global)");
            }
            out.append('\n');
            if (status != null && status.linkExists()) {
                out.append("  current:   ").append(status.linkTarget()).append('\n');
            }
        }
        out.append("Activate:    ").append(snapshot.activateFile()).append('\n');
        boolean installed = manager.profileHasBlock(snapshot.shell(), null);
        out.append("Profile:     ")
                .append(installed ? "shell integration installed" : "not installed")
                .append('\n');
        return out.toString();
    }

    @Command(name = "activate", description = "Write the activate script for the current shell "
            + "and print how to source it")
    public String activate(
            @Option(longName = "shell", description = "sh, powershell or cmd")
            String shellName) throws IOException {
        Shell shell = parseShell(shellName);
        if (shell == null) {
            shell = manager.detectedShell();
        }
        Path file = manager.writeActivation(shell);
        return switch (shell) {
            case SH -> "Run this in your shell to apply the defaults:\n  . " + file;
            case POWERSHELL -> "Run this in PowerShell to apply the defaults:\n  . " + file;
            case CMD -> "Run this in cmd.exe to apply the defaults:\n  call " + file;
        };
    }

    @Command(name = "init", description = "Install the jdkman block into your shell profile")
    public String init(
            @Option(longName = "shell", description = "sh, powershell or cmd") String shellName,
            @Option(longName = "profile", description = "explicit profile file") String profile)
            throws IOException {
        Shell shell = parseShell(shellName);
        Path target = manager.installShellIntegration(shell, path(profile));
        return "Shell integration installed into " + target
                + ". Restart your shell (or source the profile) to activate it.";
    }

    @Command(name = "uninstall", description = "Remove the jdkman block from your shell profile")
    public String uninstall(
            @Option(longName = "shell", description = "sh, powershell or cmd") String shellName,
            @Option(longName = "profile", description = "explicit profile file") String profile)
            throws IOException {
        Shell shell = parseShell(shellName);
        Path target = path(profile);
        if (target == null) {
            target = manager.defaultProfile(shell);
        }
        if (target == null) {
            return "No profile file found for this shell.";
        }
        manager.uninstallShellIntegration(shell, target);
        return "Shell integration removed from " + target + ".";
    }

    @Command(name = "scripts", description = "Regenerate the shell env scripts in the data directory")
    public String scripts() throws IOException {
        manager.writeEnvScripts();
        return "Wrote env scripts to " + manager.paths().shell();
    }

    private static Shell parseShell(String value) {
        return value == null || value.isBlank() ? null : Shell.fromName(value);
    }

    private static Path path(String value) {
        return value == null || value.isBlank() ? null : Path.of(value);
    }

    private static String capitalize(String value) {
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
