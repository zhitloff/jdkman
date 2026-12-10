package dev.jdkman.domain;

import java.util.List;

/** Static description of a supported build tool. */
public record Tool(
        String id,
        String name,
        String homeEnv,
        List<String> extraEnv,
        String executable,
        String binDir,
        String description) {

    public Tool {
        extraEnv = extraEnv == null ? List.of() : List.copyOf(extraEnv);
    }
}
