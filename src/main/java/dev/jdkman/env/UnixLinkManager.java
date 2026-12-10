package dev.jdkman.env;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/** Symlink implementation for Linux and macOS. */
public final class UnixLinkManager implements LinkManager {

    private final PathList pathList;

    public UnixLinkManager() {
        this(PathList.current());
    }

    public UnixLinkManager(PathList pathList) {
        this.pathList = Objects.requireNonNull(pathList, "pathList");
    }

    @Override
    public void ensure(Path link, Path target) throws IOException {
        Path absoluteTarget = target.toAbsolutePath().normalize();
        if (!Files.isDirectory(absoluteTarget)) {
            throw new IOException("symlink target is not a directory: " + absoluteTarget);
        }

        if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isSymbolicLink(link)) {
                throw new IOException(link + " exists and is not a symlink");
            }
            Path current = Files.readSymbolicLink(link);
            if (pathList.samePath(current.toString(), absoluteTarget.toString())) {
                return;
            }
            Files.delete(link);
        }

        Path parent = link.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.createSymbolicLink(link, absoluteTarget);
    }

    @Override
    public void remove(Path link) throws IOException {
        if (!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isSymbolicLink(link)) {
            throw new IOException(link + " is not a symlink");
        }
        Files.delete(link);
    }

    @Override
    public Optional<Path> target(Path link) throws IOException {
        if (!Files.isSymbolicLink(link)) {
            return Optional.empty();
        }
        return Optional.of(Files.readSymbolicLink(link));
    }

    @Override
    public boolean isLink(Path link) {
        return Files.isSymbolicLink(link);
    }
}
