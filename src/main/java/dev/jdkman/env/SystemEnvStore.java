package dev.jdkman.env;

import java.io.IOException;

/**
 * Read-only view of the current process environment for Unix. Persistent
 * activation is provided by the generated shell scripts instead.
 */
public final class SystemEnvStore implements EnvStore {

    @Override
    public EnvValue read(String name) {
        String value = System.getenv(name);
        return value == null ? EnvValue.absent() : EnvValue.present(value, EnvValue.KIND_SZ);
    }

    @Override
    public void write(String name, String value, int kind) throws IOException {
        throw new IOException("persistent environment is managed by shell integration");
    }

    @Override
    public void delete(String name) throws IOException {
        throw new IOException("persistent environment is managed by shell integration");
    }

    @Override
    public boolean persistent() {
        return false;
    }
}
