package dev.jdkman.catalog;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import dev.jdkman.domain.JavaVersion;

/** Ordering and spec resolution shared by Maven and Gradle. */
public final class ToolVersions {

    /** A final release sorts above every pre-release of the same numeric version. */
    private static final int STAGE_RELEASE = 6;

    private ToolVersions() {
    }

    public static List<ToolVersion> sort(Collection<ToolVersion> versions) {
        return versions.stream()
                .sorted(Comparator
                        .comparing((ToolVersion item) -> VersionKey.of(item.version()))
                        .reversed()
                        .thenComparing(item -> String.valueOf(item.version())))
                .toList();
    }

    /** Exact version wins; otherwise the spec is treated as a numeric prefix. */
    public static Optional<ToolVersion> resolve(Collection<ToolVersion> versions, String spec) {
        String wanted = spec == null ? "" : spec.trim();
        List<ToolVersion> ordered = sort(versions);
        for (ToolVersion item : ordered) {
            if (item.version() != null && item.version().equalsIgnoreCase(wanted)) {
                return Optional.of(item);
            }
        }
        return ordered.stream()
                .filter(item -> JavaVersion.parse(item.version()).matches(wanted))
                .findFirst();
    }

    /**
     * Sortable form of a build tool version: numeric core, then the qualifier
     * stage ({@code alpha} &lt; {@code beta} &lt; {@code milestone} &lt; {@code rc}
     * &lt; final) and finally the qualifier number, so {@code rc-7} sorts above
     * {@code rc-6} and {@code alpha-13} above {@code alpha-9}.
     */
    private record VersionKey(List<Integer> numbers, int stage, int qualifierNumber, String raw)
            implements Comparable<VersionKey> {

        static VersionKey of(String version) {
            String text = version == null ? "" : version.trim().toLowerCase(Locale.ROOT);
            int build = text.indexOf('+');
            if (build >= 0) {
                text = text.substring(0, build);
            }
            int dash = text.indexOf('-');
            String core = dash >= 0 ? text.substring(0, dash) : text;
            String qualifier = dash >= 0 ? text.substring(dash + 1) : "";
            return new VersionKey(
                    JavaVersion.parse(core).nums(),
                    stage(qualifier),
                    qualifierNumber(qualifier),
                    version == null ? "" : version);
        }

        private static int stage(String qualifier) {
            if (qualifier.isEmpty()) {
                return STAGE_RELEASE;
            }
            return switch (leadingWord(qualifier)) {
                case "snapshot" -> 1;
                case "alpha", "a" -> 2;
                case "beta", "b" -> 3;
                case "milestone", "m" -> 4;
                case "rc", "cr" -> 5;
                default -> 0;
            };
        }

        private static String leadingWord(String qualifier) {
            int end = 0;
            while (end < qualifier.length() && Character.isLetter(qualifier.charAt(end))) {
                end++;
            }
            return qualifier.substring(0, end);
        }

        private static int qualifierNumber(String qualifier) {
            int number = 0;
            int index = 0;
            while (index < qualifier.length()) {
                if (!Character.isDigit(qualifier.charAt(index))) {
                    index++;
                    continue;
                }
                int start = index;
                while (index < qualifier.length() && Character.isDigit(qualifier.charAt(index))) {
                    index++;
                }
                number = parseIntOrZero(qualifier.substring(start, index));
            }
            return number;
        }

        private static int parseIntOrZero(String digits) {
            try {
                return Integer.parseInt(digits);
            } catch (NumberFormatException e) {
                return 0;
            }
        }

        @Override
        public int compareTo(VersionKey other) {
            int length = Math.max(numbers.size(), other.numbers.size());
            for (int i = 0; i < length; i++) {
                int left = i < numbers.size() ? numbers.get(i) : 0;
                int right = i < other.numbers.size() ? other.numbers.get(i) : 0;
                if (left != right) {
                    return Integer.compare(left, right);
                }
            }
            int byStage = Integer.compare(stage, other.stage);
            if (byStage != 0) {
                return byStage;
            }
            int byQualifier = Integer.compare(qualifierNumber, other.qualifierNumber);
            if (byQualifier != 0) {
                return byQualifier;
            }
            return raw.compareTo(other.raw);
        }
    }
}
