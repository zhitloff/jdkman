package dev.jdkman.env;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Junction implementation for Windows, without administrator rights. */
public final class WindowsLinkManager implements LinkManager {

    private final ProcessRunner runner;
    private final PathList pathList;

    public WindowsLinkManager(ProcessRunner runner) {
        this(runner, new PathList(true));
    }

    public WindowsLinkManager(ProcessRunner runner, PathList pathList) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.pathList = Objects.requireNonNull(pathList, "pathList");
    }

    @Override
    public void ensure(Path link, Path target) throws IOException {
        Path absoluteTarget = target.toAbsolutePath().normalize();
        if (!Files.isDirectory(absoluteTarget)) {
            throw new IOException("junction target is not a directory: " + absoluteTarget);
        }

        if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
            Optional<Path> current = target(link);
            if (current.isPresent()
                    && pathList.samePath(current.get().toString(), absoluteTarget.toString())) {
                return;
            }
            remove(link);
        }

        Path parent = link.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        ProcessResult result = runner.run(List.of(
                "cmd", "/c", "mklink", "/J",
                link.toAbsolutePath().toString(),
                absoluteTarget.toString()));
        if (result.exitCode() != 0) {
            throw new IOException("mklink /J failed: " + result.stdout().trim());
        }
    }

    @Override
    public void remove(Path link) throws IOException {
        if (!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        ProcessResult result = runner.run(List.of(
                "cmd", "/c", "rmdir", link.toAbsolutePath().toString()));
        if (result.exitCode() != 0) {
            throw new IOException("rmdir failed: " + result.stdout().trim());
        }
    }

    @Override
    public Optional<Path> target(Path link) throws IOException {
        if (!Files.exists(link)) {
            return Optional.empty();
        }
        Path absolute = link.toAbsolutePath().normalize();
        Path real = link.toRealPath();
        return real.equals(absolute) ? Optional.empty() : Optional.of(real);
    }

    @Override
    public boolean isLink(Path link) {
        if (!Files.exists(link)) {
            return false;
        }
        try {
            return !link.toRealPath().equals(link.toAbsolutePath().normalize());
        } catch (IOException e) {
            return false;
        }
    }
}
