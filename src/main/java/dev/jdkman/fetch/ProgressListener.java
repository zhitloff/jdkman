package dev.jdkman.fetch;

/** Receives progress updates; implementations must be thread-safe. */
@FunctionalInterface
public interface ProgressListener {

    ProgressListener NOOP = event -> {
    };

    void onProgress(ProgressEvent event);
}
