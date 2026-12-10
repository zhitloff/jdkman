package dev.jdkman.env;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Windows HKCU\Environment access through reg.exe. */
public final class RegEnvStore implements EnvStore {

    private static final String KEY = "HKCU\\Environment";
    private static final Pattern VALUE_LINE =
            Pattern.compile("^\\s*(\\S+)\\s+(REG_[A-Z_]+)\\s+(.*)$");

    private final ProcessRunner runner;

    public RegEnvStore(ProcessRunner runner) {
        this.runner = Objects.requireNonNull(runner, "runner");
    }

    @Override
    public EnvValue read(String name) throws IOException {
        ProcessResult result = runner.run(List.of("reg", "query", KEY, "/v", name));
        if (result.exitCode() != 0) {
            return EnvValue.absent();
        }
        for (String line : result.stdout().split("\\R")) {
            Matcher matcher = VALUE_LINE.matcher(line);
            if (matcher.matches() && matcher.group(1).equalsIgnoreCase(name)) {
                int kind = "REG_EXPAND_SZ".equalsIgnoreCase(matcher.group(2))
                        ? EnvValue.KIND_EXPAND_SZ
                        : EnvValue.KIND_SZ;
                return EnvValue.present(matcher.group(3).trim(), kind);
            }
        }
        return EnvValue.absent();
    }

    @Override
    public void write(String name, String value, int kind) throws IOException {
        String type = kind == EnvValue.KIND_EXPAND_SZ ? "REG_EXPAND_SZ" : "REG_SZ";
        ProcessResult result = runner.run(List.of(
                "reg", "add", KEY, "/v", name, "/t", type, "/d", value, "/f"));
        if (result.exitCode() != 0) {
            throw new IOException("reg add failed: " + result.stdout().trim());
        }
    }

    @Override
    public void delete(String name) throws IOException {
        // A missing value is not an error for our callers.
        runner.run(List.of("reg", "delete", KEY, "/v", name, "/f"));
    }

    @Override
    public boolean persistent() {
        return true;
    }

}
