package dev.jdkman.env;

/** One environment variable value and its registry kind (Windows). */
public record EnvValue(String value, int kind, boolean present) {

    public static final int KIND_SZ = 1;
    public static final int KIND_EXPAND_SZ = 2;

    public static EnvValue absent() {
        return new EnvValue("", 0, false);
    }

    public static EnvValue present(String value, int kind) {
        return new EnvValue(value == null ? "" : value, kind, true);
    }
}
