package dev.jdkman.fetch;

public class ChecksumMismatchException extends FetchException {

    public ChecksumMismatchException(String expected, String actual) {
        super("checksum mismatch: got " + actual + ", want " + expected, false);
    }
}
