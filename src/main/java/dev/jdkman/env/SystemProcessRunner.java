package dev.jdkman.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/** Runs a command and captures its combined output. */
public final class SystemProcessRunner implements ProcessRunner {

    @Override
    public ProcessResult run(List<String> command) throws IOException {
        Objects.requireNonNull(command, "command");
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try {
            int exit = process.waitFor();
            return new ProcessResult(exit, output, "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("process interrupted", e);
        }
    }
}
