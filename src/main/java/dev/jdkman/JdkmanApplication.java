package dev.jdkman;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the jdkman shell. Without arguments the interactive REPL is
 * started; with arguments the first command is executed non-interactively, for
 * example {@code jdkman jdk list} or {@code jdkman tool install maven 3.9.9}.
 *
 * <p>Leading {@code --key=value} options are passed to Spring Boot, so the data
 * directory can be overridden with {@code --jdkman.home=/path}.
 */
@SpringBootApplication
public class JdkmanApplication {

    public static void main(String[] args) {
        LaunchPlan plan = LaunchPlan.parse(args);
        if (plan.version()) {
            System.out.println(VersionInfo.versionLine());
            return;
        }
        if (plan.help()) {
            System.out.print(usage());
            return;
        }

        plan.properties().forEach(System::setProperty);
        if (!plan.interactive()) {
            System.setProperty("spring.shell.interactive.enabled", "false");
        }
        SpringApplication.run(JdkmanApplication.class, plan.command().toArray(String[]::new));
    }

    private static String usage() {
        return """
                jdkman - command-line manager for JDK, Maven and Gradle versions.

                Usage:
                  jdkman                         start the interactive shell
                  jdkman <command> [args]        run one command and exit
                  jdkman --version               print the jdkman version
                  jdkman --help                  show this help

                Examples:
                  jdkman jdk search 21
                  jdkman jdk install temurin-21
                  jdkman jdk default temurin-21.0.5+11
                  jdkman tool install maven 3.9.9
                  jdkman env status
                  jdkman doctor

                Data directory:
                  ~/.jdkman (override with JDKMAN_HOME or --jdkman.home=<dir>)

                Inside the shell type 'help' to list all commands.
                """;
    }
}
