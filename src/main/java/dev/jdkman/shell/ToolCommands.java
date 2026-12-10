package dev.jdkman.shell;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.shell.core.command.annotation.Argument;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.CommandGroup;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.service.ManagerService;
import dev.jdkman.store.Config;
import dev.jdkman.store.InstalledTool;

/** Commands for Maven and Gradle installations. */
@Component
@CommandGroup(name = "Build tool commands", prefix = "tool")
public class ToolCommands {

    private final ManagerService manager;

    public ToolCommands(ManagerService manager) {
        this.manager = manager;
    }

    @Command(name = "list", description = "List installed Maven and Gradle versions")
    public String list(
            @Argument(index = 0, defaultValue = "all", description = "maven, gradle or all")
            String tool) {
        List<String> ids = selectedTools(tool);
        Config config = manager.config();
        List<List<String>> rows = new ArrayList<>();
        for (String id : ids) {
            for (InstalledTool item : manager.installedTools(id)) {
                boolean isDefault = item.version()
                        .equalsIgnoreCase(config.tools().get(id));
                rows.add(List.of(
                        isDefault ? "*" : " ",
                        id,
                        Tables.dash(item.version()),
                        item.path() == null ? "-" : item.path().toString()));
            }
        }
        if (rows.isEmpty()) {
            return "No build tool is installed. Use 'tool available maven' and "
                    + "'tool install maven <version>'.";
        }
        return Tables.render(List.of("", "TOOL", "VERSION", "PATH"), rows);
    }

    @Command(name = "available", description = "List available Maven or Gradle versions")
    public String available(
            @Argument(index = 0, description = "maven or gradle") String tool,
            @Option(longName = "limit", defaultValue = "20",
                    description = "maximum number of rows") int limit) throws IOException {
        String id = normalizeTool(tool);
        List<ToolVersion> versions = manager.availableToolVersions(id).stream()
                .sorted((left, right) -> {
                    if (left.stable() != right.stable()) {
                        return left.stable() ? -1 : 1;
                    }
                    return 0;
                })
                .toList();
        if (versions.isEmpty()) {
            return "No " + id + " releases found.";
        }
        List<ToolVersion> shown = versions.size() > Math.max(1, limit)
                ? versions.subList(0, Math.max(1, limit))
                : versions;
        List<List<String>> rows = new ArrayList<>();
        for (ToolVersion version : shown) {
            rows.add(List.of(
                    Tables.dash(version.version()),
                    Tables.dash(version.channel()),
                    Tables.dash(version.releasedAt())));
        }
        String table = Tables.render(List.of("VERSION", "CHANNEL", "RELEASED"), rows);
        if (versions.size() > shown.size()) {
            table += "\nShowing " + shown.size() + " of " + versions.size()
                    + " versions.\n";
        }
        return table;
    }

    @Command(name = "install", description = "Install Maven or Gradle "
            + "(for example: 'tool install maven 3.9.9')")
    public String install(
            @Argument(index = 0, description = "maven or gradle") String tool,
            @Argument(index = 1, description = "exact version or numeric prefix") String version,
            @Option(shortName = 'f', longName = "force",
                    description = "reinstall an existing version") boolean force) throws IOException {
        String id = normalizeTool(tool);
        InstalledTool installed = manager.installTool(id, version, force, new ProgressPrinter());
        StringBuilder out = new StringBuilder();
        out.append("Installed ").append(id).append(' ').append(installed.version()).append('\n');
        out.append("  home: ").append(installed.path()).append('\n');
        if (manager.config().toolVersion(id) == null) {
            out.append("Set it as default with: tool default ")
                    .append(id).append(' ').append(installed.version()).append('\n');
        }
        return out.toString();
    }

    @Command(name = "default", description = "Make an installed Maven or Gradle version the default")
    public String setDefault(
            @Argument(index = 0, description = "maven or gradle") String tool,
            @Argument(index = 1, description = "installed version") String version)
            throws IOException {
        String id = normalizeTool(tool);
        manager.setDefaultTool(id, version);
        return "Default " + id + ": " + version;
    }

    @Command(name = "unset", description = "Remove the global default for Maven or Gradle")
    public String unset(
            @Argument(index = 0, description = "maven or gradle") String tool) throws IOException {
        String id = normalizeTool(tool);
        manager.clearDefaultTool(id);
        return "Global " + id + " default cleared.";
    }

    @Command(name = "uninstall", description = "Delete an installed Maven or Gradle version")
    public String uninstall(
            @Argument(index = 0, description = "maven or gradle") String tool,
            @Argument(index = 1, description = "installed version") String version)
            throws IOException {
        String id = normalizeTool(tool);
        manager.uninstallTool(id, version);
        return "Removed " + id + " " + version + ".";
    }

    private String normalizeTool(String tool) {
        String value = tool == null ? "" : tool.trim().toLowerCase(Locale.ROOT);
        if (!manager.toolIds().contains(value)) {
            throw new IllegalArgumentException(
                    "unknown build tool: " + tool + " (expected maven or gradle)");
        }
        return value;
    }

    private List<String> selectedTools(String tool) {
        String value = tool == null ? "" : tool.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.equals("all")) {
            return manager.toolIds();
        }
        return List.of(normalizeTool(value));
    }
}
