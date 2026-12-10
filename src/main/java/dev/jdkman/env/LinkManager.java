package dev.jdkman.env;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/** Creates and removes the stable "current" links. */
public interface LinkManager {

    void ensure(Path link, Path target) throws IOException;

    void remove(Path link) throws IOException;

    Optional<Path> target(Path link) throws IOException;

    boolean isLink(Path link);
}
