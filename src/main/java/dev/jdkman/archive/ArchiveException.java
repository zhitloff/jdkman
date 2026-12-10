package dev.jdkman.archive;

import java.io.IOException;

/** Raised when an archive is malformed or contains an unsafe entry. */
public class ArchiveException extends IOException {

    public ArchiveException(String message) {
        super(message);
    }

    public ArchiveException(String message, Throwable cause) {
        super(message, cause);
    }
}
