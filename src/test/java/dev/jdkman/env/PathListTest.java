package dev.jdkman.env;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PathListTest {

    @Test
    void manipulatesPosixPath() {
        PathList pathList = new PathList(false);

        assertThat(pathList.split("/usr/bin:/bin")).containsExactly("/usr/bin", "/bin");
        assertThat(pathList.withEntry("/usr/bin:/bin", "/opt/jdk/bin"))
                .isEqualTo("/opt/jdk/bin:/usr/bin:/bin");
        assertThat(pathList.withEntry("/opt/jdk/bin:/usr/bin", "/opt/jdk/bin"))
                .isEqualTo("/opt/jdk/bin:/usr/bin");
        assertThat(pathList.withoutEntry("/opt/jdk/bin:/usr/bin", "/opt/jdk/bin"))
                .isEqualTo("/usr/bin");
        assertThat(pathList.hasEntry("/usr/bin:/bin", "/usr/bin")).isTrue();
        assertThat(pathList.hasEntry("/usr/bin:/bin", "/opt")).isFalse();
    }

    @Test
    void manipulatesWindowsPathCaseInsensitively() {
        PathList pathList = new PathList(true);

        assertThat(pathList.withEntry("C:\\Windows;C:\\Tools", "C:\\Java\\bin"))
                .isEqualTo("C:\\Java\\bin;C:\\Windows;C:\\Tools");
        assertThat(pathList.hasEntry("C:\\Windows;C:\\Tools", "c:/windows")).isTrue();
        assertThat(pathList.samePath("C:\\Java\\bin\\", "c:/java/bin")).isTrue();
        assertThat(pathList.withoutEntry("C:\\Java\\bin;C:\\Windows", "c:\\java\\bin"))
                .isEqualTo("C:\\Windows");
    }

    @Test
    void splitsWindowsStyleListEvenInPosixMode() {
        PathList pathList = new PathList(false);

        assertThat(pathList.split("C:\\Windows;D:\\Tools"))
                .containsExactly("C:\\Windows", "D:\\Tools");
    }

    @Test
    void handlesEmptyValues() {
        PathList pathList = new PathList(false);

        assertThat(pathList.split(null)).isEmpty();
        assertThat(pathList.withEntry("", "/x")).isEqualTo("/x");
        assertThat(pathList.withoutEntry("", "/x")).isEmpty();
    }
}
