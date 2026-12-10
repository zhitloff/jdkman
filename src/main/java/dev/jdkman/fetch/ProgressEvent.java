package dev.jdkman.fetch;

/** One progress update from a download or extraction step. */
public record ProgressEvent(String phase, long done, long total, String message) {
}
