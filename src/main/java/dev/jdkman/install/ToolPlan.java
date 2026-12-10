package dev.jdkman.install;

import java.nio.file.Path;

import dev.jdkman.catalog.ToolVersion;
import dev.jdkman.domain.Tool;

/** A resolved Maven/Gradle install that has not downloaded the archive yet. */
public record ToolPlan(
        Tool tool,
        ToolVersion version,
        Path destination,
        Path archive,
        String filename,
        boolean cached,
        boolean installed) {
}
