package dev.jdkman.install;

import java.io.IOException;

/** A user-facing installation failure. */
public class InstallException extends IOException {

    public InstallException(String message) {
        super(message);
    }

    public InstallException(String message, Throwable cause) {
        super(message, cause);
    }
}
