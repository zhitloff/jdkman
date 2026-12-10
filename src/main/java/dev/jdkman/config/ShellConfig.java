package dev.jdkman.config;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.shell.core.ShellRunner;
import org.springframework.shell.core.command.CommandExecutionException;
import org.springframework.shell.core.command.CommandNotFoundException;
import org.springframework.shell.core.command.ExitStatus;
import org.springframework.shell.core.command.exit.ExitStatusExceptionMapper;

/**
 * Shell error handling. Spring Shell logs command failures through the logging
 * system (which is file-only here), so non-interactive runs print a clean
 * message to stderr and exit with the mapped code instead.
 */
@Configuration
public class ShellConfig {

    @Bean
    public ExitStatusExceptionMapper jdkmanExceptionMapper() {
        return exception -> new ExitStatus(1, describe(exception));
    }

    @Bean
    public ApplicationRunner springShellApplicationRunner(ShellRunner shellRunner) {
        return arguments -> {
            try {
                shellRunner.run(arguments.getSourceArgs());
            } catch (Exception e) {
                fail(e);
            }
        };
    }

    private static void fail(Throwable error) {
        int code = 1;
        String message = null;
        Throwable current = error;
        while (current != null) {
            if (current instanceof CommandExecutionException failure && failure.getExitCode() > 0) {
                code = failure.getExitCode();
            }
            if (current instanceof CommandNotFoundException notFound) {
                message = "unknown command: " + notFound.getCommandName();
            }
            String candidate = current.getMessage();
            if (candidate != null && !candidate.isBlank()
                    && !candidate.startsWith("Unable to execute command")) {
                message = candidate;
            }
            current = current.getCause();
        }
        if (message == null || message.isBlank()) {
            message = "command failed";
        }
        System.err.println("jdkman: " + message);
        System.exit(code);
    }

    private static String describe(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
