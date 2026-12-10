package dev.jdkman.shell;

import java.util.ArrayList;
import java.util.List;

/** Minimal fixed-width table renderer for shell output. */
final class Tables {

    private Tables() {
    }

    static String render(List<String> headers, List<List<String>> rows) {
        int columns = headers.size();
        List<int[]> widths = new ArrayList<>();
        int[] actual = new int[columns];
        for (int i = 0; i < columns; i++) {
            actual[i] = headers.get(i).length();
        }
        for (List<String> row : rows) {
            for (int i = 0; i < columns && i < row.size(); i++) {
                actual[i] = Math.max(actual[i], row.get(i).length());
            }
        }
        widths.add(actual);

        StringBuilder out = new StringBuilder();
        appendRow(out, headers, actual);
        appendSeparator(out, actual);
        for (List<String> row : rows) {
            List<String> padded = new ArrayList<>(columns);
            for (int i = 0; i < columns; i++) {
                padded.add(i < row.size() ? row.get(i) : "");
            }
            appendRow(out, padded, actual);
        }
        return out.toString();
    }

    private static void appendRow(StringBuilder out, List<String> values, int[] widths) {
        for (int i = 0; i < widths.length; i++) {
            String value = values.get(i);
            out.append(value);
            if (i < widths.length - 1) {
                out.append(" ".repeat(Math.max(1, widths[i] - value.length() + 2)));
            }
        }
        out.append('\n');
    }

    private static void appendSeparator(StringBuilder out, int[] widths) {
        for (int i = 0; i < widths.length; i++) {
            out.append("-".repeat(widths[i]));
            if (i < widths.length - 1) {
                out.append("  ");
            }
        }
        out.append('\n');
    }

    static String dash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    static String size(long bytes) {
        if (bytes <= 0) {
            return "-";
        }
        String[] units = {"B", "KiB", "MiB", "GiB"};
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return unit == 0
                ? "%d %s".formatted(bytes, units[unit])
                : "%.1f %s".formatted(value, units[unit]);
    }
}
