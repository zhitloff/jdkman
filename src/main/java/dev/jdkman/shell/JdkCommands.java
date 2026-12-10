package dev.jdkman.shell;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.CommandGroup;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.shell.core.command.annotation.Argument;
import org.springframework.stereotype.Component;

import dev.jdkman.catalog.Distribution;
import dev.jdkman.catalog.JdkPackage;
import dev.jdkman.domain.DistroAliases;
import dev.jdkman.service.JdkSearchResult;
import dev.jdkman.service.ManagerService;
import dev.jdkman.store.Config;
import dev.jdkman.store.InstalledJdk;

/** Commands for searching, installing and selecting JDKs. */
@Component
@CommandGroup(name = "JDK commands", prefix = "jdk")
public class JdkCommands {

    private final ManagerService manager;

    public JdkCommands(ManagerService manager) {
        this.manager = manager;
    }

    @Command(name = "list", description = "List installed JDKs")
    public String list() {
        List<InstalledJdk> installed = manager.installedJdks();
        if (installed.isEmpty()) {
            return "No JDK is installed. Use 'jdk search' and 'jdk install <version>'.";
        }
        Config config = manager.config();
        List<List<String>> rows = new ArrayList<>();
        for (InstalledJdk jdk : installed) {
            boolean isDefault = jdk.id().equalsIgnoreCase(config.defaultJdk());
            rows.add(List.of(
                    isDefault ? "*" : " ",
                    Tables.dash(jdk.id()),
                    Tables.dash(jdk.distro()),
                    Tables.dash(jdk.javaVersion()),
                    jdk.path() == null ? "-" : jdk.path().toString()));
        }
        return Tables.render(List.of("", "ID", "DISTRO", "VERSION", "PATH"), rows);
    }

    @Command(name = "search",
            description = "Search available JDKs (for example: 'jdk search 21', "
                    + "'jdk search temurin-21', 'jdk search zulu@25')")
    public String search(
            @Argument(index = 0, defaultValue = "",
                    description = "version, distro or distro@version") String query,
            @Option(longName = "distro",
                    description = "filter by vendor; 'all' searches every vendor") String distro,
            @Option(longName = "ea", description = "include early-access builds") boolean ea,
            @Option(longName = "all", description = "show every build, not only the latest per major") boolean all,
            @Option(longName = "refresh", description = "ignore the catalog cache") boolean refresh,
            @Option(longName = "limit", defaultValue = "50",
                    description = "maximum number of rows") int limit) throws IOException {
        JdkSearchResult result = manager.searchJdks(query, distro, ea, all, refresh);
        List<JdkPackage> packages = result.packages();
        String note = result.failedVendors().isEmpty()
                ? ""
                : "\nNot searched: " + String.join(", ", result.failedVendors())
                        + " (see " + manager.paths().logs().resolve("jdkman.log") + ").\n";
        if (packages.isEmpty()) {
            return "No JDK matches " + describe(query, distro) + "." + note;
        }
        int total = packages.size();
        int max = Math.max(1, limit);
        List<JdkPackage> shown = packages.size() > max ? packages.subList(0, max) : packages;
        List<List<String>> rows = new ArrayList<>();
        for (JdkPackage item : shown) {
            rows.add(List.of(
                    Tables.dash(item.distribution()),
                    Tables.dash(item.javaVersion()),
                    Tables.dash(item.packageType()),
                    Tables.dash(item.os()) + "/" + Tables.dash(item.arch()),
                    Tables.dash(item.archiveType()),
                    Tables.size(item.sizeOrZero()),
                    Tables.dash(item.releaseStatus())));
        }
        String table = Tables.render(
                List.of("DISTRO", "VERSION", "PACKAGE", "OS/ARCH", "ARCHIVE", "SIZE", "STATUS"),
                rows);
        if (total > shown.size()) {
            table += "\nShowing " + shown.size() + " of " + total
                    + " packages. Narrow the query or raise --limit.\n";
        }
        return table + note;
    }

    @Command(name = "install", description = "Install a JDK (for example: 'jdk install 21', "
            + "'jdk install temurin-21.0.5', 'jdk install zulu@25')")
    public String install(
            @Argument(index = 0, description = "version, distro or distro@version") String spec,
            @Option(longName = "ea", description = "allow early-access builds") boolean ea,
            @Option(shortName = 'f', longName = "force", description = "reinstall an existing JDK")
            boolean force) throws IOException {
        InstalledJdk installed = manager.installJdk(spec, ea, force, new ProgressPrinter());
        StringBuilder out = new StringBuilder();
        out.append("Installed ").append(installed.id()).append('\n');
        out.append("  home: ").append(installed.path()).append('\n');
        if (manager.config().defaultJdk() == null) {
            out.append("Set it as default with: jdk default ").append(installed.id()).append('\n');
        }
        return out.toString();
    }

    @Command(name = "default", description = "Make an installed JDK the default (--clear to remove)")
    public String setDefault(
            @Argument(index = 0, defaultValue = "", description = "installed JDK id") String id,
            @Option(longName = "clear", description = "remove the global default") boolean clear)
            throws IOException {
        if (clear) {
            manager.clearDefaultJdk();
            return "Global JDK default cleared.";
        }
        if (id.isBlank()) {
            return "Specify a JDK id, for example: jdk default temurin-21.0.5+11";
        }
        manager.setDefaultJdk(id);
        return "Default JDK: " + id;
    }

    @Command(name = "uninstall", description = "Delete an installed JDK")
    public String uninstall(
            @Argument(index = 0, description = "installed JDK id") String id) throws IOException {
        manager.uninstallJdk(id);
        return "Removed " + id + ".";
    }

    @Command(name = "distros", description = "List known JDK distributions")
    public String distros(
            @Option(longName = "refresh", description = "refresh the cached vendor list")
            boolean refresh) throws IOException {
        List<Distribution> distributions = new ArrayList<>(manager.distributions(refresh));
        distributions.sort(Comparator.comparing(item -> Tables.dash(item.name())));
        if (distributions.isEmpty()) {
            return "No distributions are available.";
        }
        List<List<String>> rows = new ArrayList<>();
        for (Distribution distribution : distributions) {
            rows.add(List.of(
                    Tables.dash(distribution.name()),
                    Tables.dash(distribution.apiParameter()),
                    Tables.dash(distribution.vendor()),
                    distribution.maintainedEnabled() ? "yes" : "no"));
        }
        return Tables.render(List.of("NAME", "PARAMETER", "VENDOR", "MAINTAINED"), rows);
    }

    private static String describe(String query, String distro) {
        List<String> parts = new ArrayList<>();
        if (query != null && !query.isBlank()) {
            parts.add(query);
        }
        if (distro != null && !distro.isBlank()) {
            parts.add(DistroAliases.isAll(distro) ? "in any vendor" : distro);
        }
        if (parts.isEmpty()) {
            return "the current platform";
        }
        return String.join(" ", parts);
    }
}
