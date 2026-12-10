package dev.jdkman.fetch;

public class SizeMismatchException extends FetchException {

    public SizeMismatchException(long actual, long expected) {
        super("size mismatch: got " + actual + " bytes, want " + expected, false);
    }
}
