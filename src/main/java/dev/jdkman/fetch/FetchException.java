package dev.jdkman.fetch;

import java.io.IOException;

/** Network or HTTP failure. Non-retryable failures are rethrown immediately. */
public class FetchException extends IOException {

    private final boolean retryable;

    public FetchException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public FetchException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
