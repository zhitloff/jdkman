package dev.jdkman.env;

import java.io.IOException;

/** Persistent per-user environment variables. */
public interface EnvStore {

    EnvValue read(String name) throws IOException;

    void write(String name, String value, int kind) throws IOException;

    void delete(String name) throws IOException;

    /** True when write/delete persist beyond the current process. */
    boolean persistent();
}
