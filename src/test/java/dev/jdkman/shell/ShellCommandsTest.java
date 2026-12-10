package dev.jdkman.shell;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.shell.core.command.CommandRegistry;

@SpringBootTest(properties = {
        "jdkman.home=target/test-shell-home",
        "spring.shell.interactive.enabled=false",
        "logging.file.name=target/test-shell-home/logs/jdkman-test.log"})
class ShellCommandsTest {

    @Autowired
    private CommandRegistry registry;

    @Test
    void registersJdkCommands() {
        assertThat(registry.getCommandByName("jdk list")).isNotNull();
        assertThat(registry.getCommandByName("jdk search")).isNotNull();
        assertThat(registry.getCommandByName("jdk install")).isNotNull();
        assertThat(registry.getCommandByName("jdk default")).isNotNull();
        assertThat(registry.getCommandByName("jdk uninstall")).isNotNull();
        assertThat(registry.getCommandByName("jdk distros")).isNotNull();
    }

    @Test
    void registersToolEnvironmentAndDoctorCommands() {
        assertThat(registry.getCommandByName("tool list")).isNotNull();
        assertThat(registry.getCommandByName("tool available")).isNotNull();
        assertThat(registry.getCommandByName("tool install")).isNotNull();
        assertThat(registry.getCommandByName("env status")).isNotNull();
        assertThat(registry.getCommandByName("env init")).isNotNull();
        assertThat(registry.getCommandByName("doctor")).isNotNull();
    }

    @Test
    void groupsCommandsForHelpOutput() {
        List<String> groups = registry.getCommands().stream()
                .map(command -> command.getGroup())
                .filter(group -> group != null)
                .distinct()
                .toList();

        assertThat(groups)
                .contains("JDK commands", "Build tool commands", "Environment commands", "Diagnostics");
    }
}
