package dev.jdkman.doctor;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.ToolEnv;

/** Snapshot of the environment shown by the Doctor tab. */
public record DoctorReport(
        String home,
        String appVersion,
        String runtimeVersion,
        String shell,
        String defaultJdk,
        Map<String, String> defaultTools,
        GlobalEnv.Status global,
        Map<String, ToolEnv.ToolStatus> tools,
        int installedJdks,
        String externalJavaHome,
        String externalJava,
        List<String> warnings) {

    public DoctorReport {
        defaultTools = defaultTools == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(defaultTools));
        tools = tools == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(tools));
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public List<String> rows(boolean verbose) {
        List<String> rows = new ArrayList<>();
        rows.add("Data home:         " + home);
        rows.add("Vendors config:    " + vendorsPath());
        rows.add("jdkman:            " + appVersion);
        rows.add("Bundled Java:      " + runtimeVersion);
        rows.add("Shell integration: " + shell);
        rows.add("Default JDK:       " + orDash(defaultJdk));
        rows.add("Global default:    " + (global.enabled()
                ? "enabled (" + orDash(global.jdkId()) + ")"
                : "not configured"));
        if (global.enabled() && !global.linkExists()) {
            rows.add("Current link:      missing");
        } else if (global.linkExists()) {
            rows.add("Current link:      " + global.linkTarget());
        }
        rows.add("Installed JDKs:    " + installedJdks);

        for (String toolId : List.of("maven", "gradle")) {
            ToolEnv.ToolStatus status = tools.get(toolId);
            String value = orDash(defaultTools.get(toolId));
            if (status != null && status.enabled()) {
                value += " (global)";
            }
            rows.add(capitalize(toolId) + " default:    " + value);
        }

        if (notBlank(externalJavaHome) || notBlank(externalJava)) {
            if (verbose) {
                rows.add("");
                rows.add("External environment (not managed by jdkman):");
                if (notBlank(externalJavaHome)) {
                    rows.add("  JAVA_HOME: " + externalJavaHome);
                }
                if (notBlank(externalJava)) {
                    rows.add("  java:      " + externalJava);
                }
            } else {
                rows.add("External Java:     present (use --verbose to show)");
            }
        }

        if (!warnings.isEmpty()) {
            rows.add("");
            rows.add("Warnings:");
            for (String warning : warnings) {
                rows.add("  - " + warning);
            }
        }
        return List.copyOf(rows);
    }

    private static String orDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private String vendorsPath() {
        if (home == null || home.isBlank()) {
            return "-";
        }
        try {
            return Path.of(home).resolve("vendors.json").toString();
        } catch (InvalidPathException e) {
            return home + "/vendors.json";
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String capitalize(String value) {
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
