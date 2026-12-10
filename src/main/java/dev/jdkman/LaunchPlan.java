package dev.jdkman;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits process arguments into Spring Boot options and shell command tokens.
 *
 * <p>Spring Shell executes every raw application argument as one command line,
 * so a {@code --key=value} option passed to Spring Boot would otherwise become
 * part of the command. Leading {@code --key=value} options are therefore
 * applied as system properties, and only the remaining tokens are handed to
 * Spring Shell. When command tokens are present, interactive mode is turned off
 * automatically.
 */
record LaunchPlan(Map<String, String> properties, List<String> command, boolean version, boolean help) {

    static LaunchPlan parse(String[] args) {
        Map<String, String> properties = new LinkedHashMap<>();
        List<String> command = new ArrayList<>();
        boolean version = false;
        boolean help = false;

        int index = 0;
        while (index < args.length) {
            String arg = args[index];
            if (arg.startsWith("--") && arg.contains("=")) {
                String option = arg.substring(2);
                int eq = option.indexOf('=');
                properties.put(option.substring(0, eq), option.substring(eq + 1));
                index++;
                continue;
            }
            break;
        }
        for (int i = index; i < args.length; i++) {
            command.add(args[i]);
        }

        if (command.size() == 1) {
            String only = command.getFirst();
            version = "--version".equals(only) || "-V".equals(only);
            help = "--help".equals(only) || "-h".equals(only);
        }
        return new LaunchPlan(properties, List.copyOf(command), version, help);
    }

    boolean interactive() {
        return command.isEmpty();
    }
}
