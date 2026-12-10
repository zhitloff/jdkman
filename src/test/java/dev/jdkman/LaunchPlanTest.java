package dev.jdkman;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LaunchPlanTest {

    @Test
    void noArgumentsStartsInteractiveShell() {
        LaunchPlan plan = LaunchPlan.parse(new String[0]);

        assertThat(plan.interactive()).isTrue();
        assertThat(plan.command()).isEmpty();
        assertThat(plan.properties()).isEmpty();
    }

    @Test
    void leadingPropertiesBecomeSystemProperties() {
        LaunchPlan plan = LaunchPlan.parse(new String[] {
                "--jdkman.home=/tmp/home",
                "--logging.level.root=DEBUG",
                "jdk", "list"});

        assertThat(plan.properties())
                .containsEntry("jdkman.home", "/tmp/home")
                .containsEntry("logging.level.root", "DEBUG");
        assertThat(plan.command()).containsExactly("jdk", "list");
        assertThat(plan.interactive()).isFalse();
    }

    @Test
    void commandOptionsStayWithTheCommand() {
        LaunchPlan plan = LaunchPlan.parse(new String[] {
                "jdk", "install", "21", "--force"});

        assertThat(plan.properties()).isEmpty();
        assertThat(plan.command()).containsExactly("jdk", "install", "21", "--force");
        assertThat(plan.interactive()).isFalse();
    }

    @Test
    void recognizesVersionAndHelp() {
        assertThat(LaunchPlan.parse(new String[] {"--version"}).version()).isTrue();
        assertThat(LaunchPlan.parse(new String[] {"-V"}).version()).isTrue();
        assertThat(LaunchPlan.parse(new String[] {"--help"}).help()).isTrue();
        assertThat(LaunchPlan.parse(new String[] {"-h"}).help()).isTrue();
    }

    @Test
    void versionIsNotDetectedWhenMoreArgumentsFollow() {
        LaunchPlan plan = LaunchPlan.parse(new String[] {"--version", "jdk", "list"});

        assertThat(plan.version()).isFalse();
        assertThat(plan.command()).containsExactly("--version", "jdk", "list");
    }
}
