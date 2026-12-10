package dev.jdkman.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.jdkman.domain.Platform;
import dev.jdkman.store.Paths;

/** Generates shell snippets and installs them into a user's profile. */
public final class ShellIntegration {

    public static final String START_MARKER = ">>> jdkman >>>";
    public static final String END_MARKER = "<<< jdkman <<<";

    private final Paths paths;
    private final Platform platform;
    private final Map<String, String> environment;

    public ShellIntegration(Paths paths) {
        this(paths, Platform.current(), System.getenv());
    }

    public ShellIntegration(Paths paths, Platform platform, Map<String, String> environment) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.platform = Objects.requireNonNull(platform, "platform");
        this.environment = environment == null ? Map.of() : Map.copyOf(environment);
    }

    public Shell detect() {
        return Shell.detect(platform, environment);
    }

    public Path envFile(Shell shell) {
        return paths.shell().resolve(switch (shell) {
            case SH -> "env.sh";
            case POWERSHELL -> "env.ps1";
            case CMD -> "env.cmd";
        });
    }

    public Path activateFile(Shell shell) {
        return paths.home().resolve(switch (shell) {
            case SH -> "activate.sh";
            case POWERSHELL -> "activate.ps1";
            case CMD -> "activate.cmd";
        });
    }

    public String generateEnv(Shell shell) {
        return switch (shell) {
            case SH -> renderEnvSh();
            case POWERSHELL -> renderEnvPs();
            case CMD -> renderEnvCmd();
        };
    }

    public String generateActivate(Shell shell) {
        return switch (shell) {
            case SH -> renderActivateSh();
            case POWERSHELL -> renderActivatePs();
            case CMD -> renderActivateCmd();
        };
    }

    public void writeEnvScripts() throws IOException {
        paths.ensure();
        for (Shell shell : Shell.values()) {
            Files.writeString(envFile(shell), generateEnv(shell), StandardCharsets.UTF_8);
        }
    }

    public void writeActivate(Shell shell) throws IOException {
        paths.ensure();
        Files.writeString(activateFile(shell), generateActivate(shell), StandardCharsets.UTF_8);
    }

    public void clearActivate(Shell shell) throws IOException {
        Files.deleteIfExists(activateFile(shell));
    }

    public Optional<Path> defaultProfile(Shell shell) {
        Path userHome = Path.of(System.getProperty("user.home"));
        return switch (shell) {
            case SH -> {
                String currentShell = environment.getOrDefault("SHELL", "").toLowerCase(Locale.ROOT);
                if (currentShell.contains("zsh")) {
                    yield Optional.of(userHome.resolve(".zshrc"));
                }
                if (currentShell.contains("bash")) {
                    yield Optional.of(userHome.resolve(".bashrc"));
                }
                yield Optional.of(userHome.resolve(".profile"));
            }
            case POWERSHELL -> Optional.of(platform.isWindows()
                    ? userHome.resolve("Documents/PowerShell/Microsoft.PowerShell_profile.ps1")
                    : userHome.resolve(".config/powershell/Microsoft.PowerShell_profile.ps1"));
            case CMD -> Optional.empty();
        };
    }

    public void installIntoProfile(Shell shell, Path profile) throws IOException {
        Objects.requireNonNull(profile, "profile");
        paths.ensure();
        writeEnvScripts();

        String existing = Files.isRegularFile(profile)
                ? Files.readString(profile, StandardCharsets.UTF_8)
                : "";
        if (!existing.isBlank()) {
            Path backup = profile.resolveSibling(profile.getFileName() + ".jdkman.bak");
            Files.createDirectories(profile.toAbsolutePath().getParent());
            Files.copy(profile, backup, StandardCopyOption.REPLACE_EXISTING);
        } else {
            Path parent = profile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        }

        String updated = removeBlock(existing, shell) + block(shell);
        Files.writeString(profile, updated, StandardCharsets.UTF_8);
    }

    public void uninstallFromProfile(Shell shell, Path profile) throws IOException {
        if (!Files.isRegularFile(profile)) {
            return;
        }
        String existing = Files.readString(profile, StandardCharsets.UTF_8);
        Files.writeString(profile, removeBlock(existing, shell), StandardCharsets.UTF_8);
    }

    public boolean profileHasBlock(Shell shell, Path profile) throws IOException {
        if (!Files.isRegularFile(profile)) {
            return false;
        }
        return Files.readString(profile, StandardCharsets.UTF_8).contains(startMarker(shell));
    }

    private String block(Shell shell) {
        String envFile = envFile(shell).toString();
        return switch (shell) {
            case SH -> """
                    # %s
                    if [ -f %s ]; then . %s; fi
                    # %s
                    """.formatted(START_MARKER, shQuote(envFile), shQuote(envFile), END_MARKER);
            case POWERSHELL -> """
                    # %s
                    if (Test-Path %s) { . %s }
                    # %s
                    """.formatted(START_MARKER, psQuote(envFile), psQuote(envFile), END_MARKER);
            case CMD -> """
                    REM %s
                    call "%s"
                    REM %s
                    """.formatted(START_MARKER, envFile, END_MARKER);
        };
    }

    private String removeBlock(String content, Shell shell) {
        String start = startMarker(shell);
        String end = endMarker(shell);
        int from = content.indexOf(start);
        while (from >= 0) {
            int to = content.indexOf(end, from);
            if (to < 0) {
                break;
            }
            content = content.substring(0, from) + content.substring(to + end.length());
            from = content.indexOf(start);
        }
        return content;
    }

    private static String startMarker(Shell shell) {
        return shell == Shell.CMD ? "REM " + START_MARKER : "# " + START_MARKER;
    }

    private static String endMarker(Shell shell) {
        return shell == Shell.CMD ? "REM " + END_MARKER : "# " + END_MARKER;
    }

    private String renderEnvSh() {
        String home = shQuote(paths.home().toString());
        String current = shQuote(paths.currentHome().toString());
        String maven = shQuote(paths.currentTool("maven").toString());
        String gradle = shQuote(paths.currentTool("gradle").toString());
        String activate = shQuote(activateFile(Shell.SH).toString());
        return """
                # jdkman shell integration
                export JDKMAN_HOME=%s
                export JDKMAN_SHELL=sh
                jdkman_path_strip() {
                    _jdkman_remove="$1"
                    _jdkman_ifs="$IFS"
                    IFS=:
                    _jdkman_out=""
                    for _jdkman_p in $PATH; do
                        [ "$_jdkman_p" = "$_jdkman_remove" ] && continue
                        if [ -n "$_jdkman_out" ]; then _jdkman_out="$_jdkman_out:"; fi
                        _jdkman_out="$_jdkman_out$_jdkman_p"
                    done
                    IFS="$_jdkman_ifs"
                    PATH="$_jdkman_out"
                }
                if [ -d %s ]; then
                    if [ -n "${JDKMAN_JAVA_HOME:-}" ]; then jdkman_path_strip "$JDKMAN_JAVA_HOME/bin"; fi
                    export JAVA_HOME=%s
                    export JDKMAN_JAVA_HOME="$JAVA_HOME"
                    jdkman_path_strip "$JAVA_HOME/bin"
                    export PATH="$JAVA_HOME/bin:$PATH"
                fi
                if [ -d %s ]; then
                    if [ -n "${MAVEN_HOME:-}" ]; then jdkman_path_strip "$MAVEN_HOME/bin"; fi
                    export MAVEN_HOME=%s
                    export M2_HOME="$MAVEN_HOME"
                    jdkman_path_strip "$MAVEN_HOME/bin"
                    export PATH="$MAVEN_HOME/bin:$PATH"
                fi
                if [ -d %s ]; then
                    if [ -n "${GRADLE_HOME:-}" ]; then jdkman_path_strip "$GRADLE_HOME/bin"; fi
                    export GRADLE_HOME=%s
                    jdkman_path_strip "$GRADLE_HOME/bin"
                    export PATH="$GRADLE_HOME/bin:$PATH"
                fi
                jdkman() {
                    command jdkman "$@"
                    _jdkman_rc=$?
                    if [ -f %s ]; then
                        . %s
                        rm -f %s
                    fi
                    return $_jdkman_rc
                }
                """.formatted(
                home,
                current,
                current,
                maven,
                maven,
                gradle,
                gradle,
                activate,
                activate,
                activate);
    }

    private String renderActivateSh() {
        String home = shQuote(paths.home().toString());
        String current = shQuote(paths.currentHome().toString());
        String maven = shQuote(paths.currentTool("maven").toString());
        String gradle = shQuote(paths.currentTool("gradle").toString());
        return """
                # jdkman activate-on-exit
                export JDKMAN_HOME=%s
                export JDKMAN_SHELL=sh
                jdkman_path_strip() {
                    _jdkman_remove="$1"
                    _jdkman_ifs="$IFS"
                    IFS=:
                    _jdkman_out=""
                    for _jdkman_p in $PATH; do
                        [ "$_jdkman_p" = "$_jdkman_remove" ] && continue
                        if [ -n "$_jdkman_out" ]; then _jdkman_out="$_jdkman_out:"; fi
                        _jdkman_out="$_jdkman_out$_jdkman_p"
                    done
                    IFS="$_jdkman_ifs"
                    PATH="$_jdkman_out"
                }
                if [ -z "${JDKMAN_JAVA_HOME:-}" ] && [ -n "${JAVA_HOME:-}" ]; then
                    export JDKMAN_SAVED_JAVA_HOME="$JAVA_HOME"
                fi
                if [ -d %s ]; then
                    if [ -n "${JDKMAN_JAVA_HOME:-}" ]; then jdkman_path_strip "$JDKMAN_JAVA_HOME/bin"; fi
                    export JAVA_HOME=%s
                    export JDKMAN_JAVA_HOME="$JAVA_HOME"
                    jdkman_path_strip "$JAVA_HOME/bin"
                    export PATH="$JAVA_HOME/bin:$PATH"
                fi
                if [ -d %s ]; then
                    if [ -n "${MAVEN_HOME:-}" ]; then jdkman_path_strip "$MAVEN_HOME/bin"; fi
                    export MAVEN_HOME=%s
                    export M2_HOME="$MAVEN_HOME"
                    jdkman_path_strip "$MAVEN_HOME/bin"
                    export PATH="$MAVEN_HOME/bin:$PATH"
                fi
                if [ -d %s ]; then
                    if [ -n "${GRADLE_HOME:-}" ]; then jdkman_path_strip "$GRADLE_HOME/bin"; fi
                    export GRADLE_HOME=%s
                    jdkman_path_strip "$GRADLE_HOME/bin"
                    export PATH="$GRADLE_HOME/bin:$PATH"
                fi
                """.formatted(
                home,
                current,
                current,
                maven,
                maven,
                gradle,
                gradle);
    }

    private String renderEnvPs() {
        String home = psQuote(paths.home().toString());
        String current = psQuote(paths.currentHome().toString());
        String maven = psQuote(paths.currentTool("maven").toString());
        String gradle = psQuote(paths.currentTool("gradle").toString());
        String activate = psQuote(activateFile(Shell.POWERSHELL).toString());
        return """
                # jdkman shell integration
                $env:JDKMAN_HOME = %s
                $env:JDKMAN_SHELL = 'powershell'
                function global:jdkman_path_strip([string]$entry) {
                    if (-not $env:Path) { return }
                    $parts = $env:Path -split ';' | Where-Object { $_ -and $_ -ne $entry }
                    $env:Path = ($parts -join ';')
                }
                function global:jdkman_path_prepend([string]$entry) {
                    jdkman_path_strip $entry
                    if ($env:Path) { $env:Path = "$entry;$env:Path" } else { $env:Path = $entry }
                }
                if (Test-Path %s) {
                    if ($env:JDKMAN_JAVA_HOME) { jdkman_path_strip (Join-Path $env:JDKMAN_JAVA_HOME 'bin') }
                    $env:JAVA_HOME = %s
                    $env:JDKMAN_JAVA_HOME = $env:JAVA_HOME
                    jdkman_path_prepend (Join-Path $env:JAVA_HOME 'bin')
                }
                if (Test-Path %s) {
                    if ($env:MAVEN_HOME) { jdkman_path_strip (Join-Path $env:MAVEN_HOME 'bin') }
                    $env:MAVEN_HOME = %s
                    $env:M2_HOME = $env:MAVEN_HOME
                    jdkman_path_prepend (Join-Path $env:MAVEN_HOME 'bin')
                }
                if (Test-Path %s) {
                    if ($env:GRADLE_HOME) { jdkman_path_strip (Join-Path $env:GRADLE_HOME 'bin') }
                    $env:GRADLE_HOME = %s
                    jdkman_path_prepend (Join-Path $env:GRADLE_HOME 'bin')
                }
                $global:JDKMAN_EXE = (Get-Command jdkman -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1).Source
                function global:jdkman {
                    if (-not $global:JDKMAN_EXE) { throw 'jdkman binary not found on PATH' }
                    & $global:JDKMAN_EXE @args
                    if (Test-Path %s) {
                        . %s
                        Remove-Item %s -ErrorAction SilentlyContinue
                    }
                }
                """.formatted(
                home,
                current,
                current,
                maven,
                maven,
                gradle,
                gradle,
                activate,
                activate,
                activate);
    }

    private String renderActivatePs() {
        String home = psQuote(paths.home().toString());
        String current = psQuote(paths.currentHome().toString());
        String maven = psQuote(paths.currentTool("maven").toString());
        String gradle = psQuote(paths.currentTool("gradle").toString());
        return """
                # jdkman activate-on-exit
                $env:JDKMAN_HOME = %s
                $env:JDKMAN_SHELL = 'powershell'
                function global:jdkman_path_strip([string]$entry) {
                    if (-not $env:Path) { return }
                    $parts = $env:Path -split ';' | Where-Object { $_ -and $_ -ne $entry }
                    $env:Path = ($parts -join ';')
                }
                function global:jdkman_path_prepend([string]$entry) {
                    jdkman_path_strip $entry
                    if ($env:Path) { $env:Path = "$entry;$env:Path" } else { $env:Path = $entry }
                }
                if (-not $env:JDKMAN_JAVA_HOME -and $env:JAVA_HOME) {
                    $env:JDKMAN_SAVED_JAVA_HOME = $env:JAVA_HOME
                }
                if (Test-Path %s) {
                    if ($env:JDKMAN_JAVA_HOME) { jdkman_path_strip (Join-Path $env:JDKMAN_JAVA_HOME 'bin') }
                    $env:JAVA_HOME = %s
                    $env:JDKMAN_JAVA_HOME = $env:JAVA_HOME
                    jdkman_path_prepend (Join-Path $env:JAVA_HOME 'bin')
                }
                if (Test-Path %s) {
                    if ($env:MAVEN_HOME) { jdkman_path_strip (Join-Path $env:MAVEN_HOME 'bin') }
                    $env:MAVEN_HOME = %s
                    $env:M2_HOME = $env:MAVEN_HOME
                    jdkman_path_prepend (Join-Path $env:MAVEN_HOME 'bin')
                }
                if (Test-Path %s) {
                    if ($env:GRADLE_HOME) { jdkman_path_strip (Join-Path $env:GRADLE_HOME 'bin') }
                    $env:GRADLE_HOME = %s
                    jdkman_path_prepend (Join-Path $env:GRADLE_HOME 'bin')
                }
                """.formatted(
                home,
                current,
                current,
                maven,
                maven,
                gradle,
                gradle);
    }

    private String renderEnvCmd() {
        String home = paths.home().toString();
        return """
                set "JDKMAN_SHELL=cmd"
                if exist "%s\\current\\" (
                    set "JAVA_HOME=%s\\current"
                    set "JDKMAN_JAVA_HOME=%%JAVA_HOME%%"
                    set "PATH=%%JAVA_HOME%%\\bin;%%PATH%%"
                )
                if exist "%s\\current-maven\\" (
                    set "MAVEN_HOME=%s\\current-maven"
                    set "M2_HOME=%%MAVEN_HOME%%"
                    set "PATH=%%MAVEN_HOME%%\\bin;%%PATH%%"
                )
                if exist "%s\\current-gradle\\" (
                    set "GRADLE_HOME=%s\\current-gradle"
                    set "PATH=%%GRADLE_HOME%%\\bin;%%PATH%%"
                )
                """.formatted(home, home, home, home, home, home);
    }

    private String renderActivateCmd() {
        return renderEnvCmd();
    }

    private static String shQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static String psQuote(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
