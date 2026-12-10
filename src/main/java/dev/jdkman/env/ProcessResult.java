package dev.jdkman.env;

public record ProcessResult(int exitCode, String stdout, String stderr) {
}
