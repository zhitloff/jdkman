package dev.jdkman.domain;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Maven and Gradle definitions, with platform-specific executable names. */
public final class ToolRegistry {

    public static final String MAVEN = "maven";
    public static final String GRADLE = "gradle";

    private static final List<String> NAMES = List.of(MAVEN, GRADLE);

    private ToolRegistry() {
    }

    public static Tool maven(Platform platform) {
        return new Tool(
                MAVEN,
                "Maven",
                "MAVEN_HOME",
                List.of("M2_HOME"),
                platform.isWindows() ? "mvn.cmd" : "mvn",
                "bin",
                "Apache Maven build tool");
    }

    public static Tool gradle(Platform platform) {
        return new Tool(
                GRADLE,
                "Gradle",
                "GRADLE_HOME",
                List.of(),
                platform.isWindows() ? "gradle.bat" : "gradle",
                "bin",
                "Gradle build tool");
    }

    public static Optional<Tool> lookup(String id, Platform platform) {
        String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case MAVEN -> Optional.of(maven(platform));
            case GRADLE -> Optional.of(gradle(platform));
            default -> Optional.empty();
        };
    }

    public static Optional<Tool> lookup(String id) {
        return lookup(id, Platform.current());
    }

    public static List<Tool> all(Platform platform) {
        return List.of(maven(platform), gradle(platform));
    }

    public static List<String> names() {
        return NAMES;
    }
}
