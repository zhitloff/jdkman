package dev.jdkman.env;

import java.util.Locale;
import java.util.Map;

import dev.jdkman.domain.Platform;

/** Shells supported by the generated integration snippets. */
public enum Shell {
    SH,
    POWERSHELL,
    CMD;

    public static Shell fromName(String value) {
        String name = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (name) {
            case "sh", "bash", "zsh", "dash" -> SH;
            case "powershell", "pwsh", "ps" -> POWERSHELL;
            case "cmd", "cmd.exe" -> CMD;
            default -> throw new IllegalArgumentException("unsupported shell: " + value);
        };
    }

    public static Shell detect(Platform platform, Map<String, String> environment) {
        Map<String, String> env = environment == null ? Map.of() : environment;
        String override = env.get("JDKMAN_SHELL");
        if (override != null && !override.isBlank()) {
            return fromName(override);
        }
        if (env.containsKey("PSModulePath")) {
            return POWERSHELL;
        }
        String shell = env.getOrDefault("SHELL", "").toLowerCase(Locale.ROOT);
        if (shell.contains("zsh") || shell.contains("bash") || shell.endsWith("/sh")) {
            return SH;
        }
        String comspec = env.getOrDefault("COMSPEC", "").toLowerCase(Locale.ROOT);
        if (comspec.contains("cmd")) {
            return CMD;
        }
        return platform.isWindows() ? POWERSHELL : SH;
    }
}
