package dev.jdkman.shell;

import java.io.IOException;

import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

import dev.jdkman.doctor.DoctorReport;
import dev.jdkman.service.ManagerService;

/** Diagnostics command. */
@Component
public class DoctorCommands {

    private final ManagerService manager;

    public DoctorCommands(ManagerService manager) {
        this.manager = manager;
    }

    @Command(name = "doctor", group = "Diagnostics",
            description = "Check the jdkman installation and shell environment")
    public String doctor(
            @Option(shortName = 'v', longName = "verbose",
                    description = "show external environment details") boolean verbose)
            throws IOException {
        DoctorReport report = manager.doctorReport();
        return String.join(System.lineSeparator(), report.rows(verbose)) + System.lineSeparator();
    }
}
