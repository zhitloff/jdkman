package dev.jdkman.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed Java version. Only numeric parts participate in the main comparison;
 * the build number after '+' and the EA marker are tie-breakers. The accepted
 * shapes are the ones returned by Foojay: "21.0.13.1+2", "25-ea+36",
 * "8.0.512+9" and legacy "1.8.0_402".
 */
public record JavaVersion(String raw, List<Integer> nums, int build, boolean ea)
        implements Comparable<JavaVersion> {

    public JavaVersion {
        raw = raw == null ? "" : raw.trim();
        nums = nums == null ? List.of() : List.copyOf(nums);
    }

    public static JavaVersion parse(String value) {
        String raw = value == null ? "" : value.trim();
        String text = raw.toLowerCase(Locale.ROOT);
        if (text.startsWith("v")) {
            text = text.substring(1);
        }

        int plus = text.indexOf('+');
        String main = plus >= 0 ? text.substring(0, plus) : text;
        String buildPart = plus >= 0 ? text.substring(plus + 1) : "";
        int build = leadingInt(buildPart);

        boolean ea = false;
        int dash = main.indexOf('-');
        if (dash >= 0) {
            ea = dash + 1 < main.length();
            main = main.substring(0, dash);
        }

        List<Integer> nums = new ArrayList<>();
        if (!main.isEmpty()) {
            for (String part : main.split("\\.", -1)) {
                if (!part.isEmpty() && Character.isDigit(part.charAt(0))) {
                    nums.add(leadingInt(part));
                }
            }
        }

        return new JavaVersion(raw, nums, build, ea);
    }

    private static int leadingInt(String value) {
        int end = 0;
        while (end < value.length() && Character.isDigit(value.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(value.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public int compareTo(JavaVersion other) {
        int length = Math.max(nums.size(), other.nums.size());
        for (int i = 0; i < length; i++) {
            int left = i < nums.size() ? nums.get(i) : 0;
            int right = i < other.nums.size() ? other.nums.get(i) : 0;
            if (left != right) {
                return Integer.compare(left, right);
            }
        }
        if (ea != other.ea) {
            return ea ? -1 : 1;
        }
        return Integer.compare(build, other.build);
    }

    /** Numeric-prefix match: "21", "21.0" or a full "21.0.13.1". */
    public boolean matches(String spec) {
        String value = spec == null ? "" : spec.trim();
        if (value.isEmpty()) {
            return true;
        }

        JavaVersion expected = parse(value);
        if (expected.nums.isEmpty()) {
            return raw.equalsIgnoreCase(value);
        }
        if (expected.nums.size() > nums.size()) {
            return false;
        }
        for (int i = 0; i < expected.nums.size(); i++) {
            if (!nums.get(i).equals(expected.nums.get(i))) {
                return false;
            }
        }
        return !expected.ea || ea;
    }

    public int major() {
        return nums.isEmpty() ? 0 : nums.getFirst();
    }

    @Override
    public String toString() {
        return raw;
    }
}
