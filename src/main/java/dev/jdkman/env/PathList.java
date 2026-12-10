package dev.jdkman.env;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** PATH-style list manipulation with Windows and POSIX rules. */
public final class PathList {

    private final boolean windows;

    public PathList(boolean windows) {
        this.windows = windows;
    }

    public static PathList current() {
        return new PathList(dev.jdkman.domain.Platform.current().isWindows());
    }

    public boolean windows() {
        return windows;
    }

    public String separator() {
        return windows ? ";" : ":";
    }

    public List<String> split(String pathValue) {
        String value = pathValue == null ? "" : pathValue.trim();
        if (value.isEmpty()) {
            return List.of();
        }
        String separator = windows || value.indexOf(';') >= 0 || hasWindowsDrive(value) ? ";" : ":";
        return Arrays.stream(value.split(Pattern.quote(separator), -1))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    public String withEntry(String pathValue, String entry) {
        String wanted = Objects.requireNonNull(entry, "entry").trim();
        List<String> rest = split(pathValue).stream()
                .filter(part -> !samePath(part, wanted))
                .toList();
        if (rest.isEmpty()) {
            return wanted;
        }
        return wanted + separator() + rest.stream().collect(Collectors.joining(separator()));
    }

    public String withoutEntry(String pathValue, String entry) {
        return split(pathValue).stream()
                .filter(part -> !samePath(part, entry))
                .collect(Collectors.joining(separator()));
    }

    public boolean hasEntry(String pathValue, String entry) {
        return split(pathValue).stream().anyMatch(part -> samePath(part, entry));
    }

    public boolean samePath(String left, String right) {
        return normalize(left).equals(normalize(right));
    }

    private String normalize(String value) {
        String path = value == null ? "" : value.trim().replace('\\', '/');
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return windows ? path.toLowerCase(Locale.ROOT) : path;
    }

    private static boolean hasWindowsDrive(String value) {
        return value.length() >= 2
                && value.charAt(1) == ':'
                && Character.isLetter(value.charAt(0));
    }
}
