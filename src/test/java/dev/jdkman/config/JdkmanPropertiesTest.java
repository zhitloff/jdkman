package dev.jdkman.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class JdkmanPropertiesTest {

    @Test
    void providesDefaults() {
        JdkmanProperties properties = new JdkmanProperties(null, null, null);

        assertThat(properties.home().toString()).endsWith(".jdkman");
        assertThat(properties.home().isAbsolute()).isTrue();
        assertThat(properties.userAgent()).isEqualTo("jdkman/dev");
        assertThat(properties.http().connectTimeout()).isEqualTo(Duration.ofSeconds(15));
        assertThat(properties.http().requestTimeout()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void keepsExplicitValues() {
        Path home = Path.of("/tmp/data");
        JdkmanProperties properties = new JdkmanProperties(
                home,
                "jdkman/test",
                new JdkmanProperties.Http(Duration.ofSeconds(1), Duration.ofSeconds(2)));

        assertThat(properties.home()).isEqualTo(home.toAbsolutePath().normalize());
        assertThat(properties.userAgent()).isEqualTo("jdkman/test");
        assertThat(properties.http().connectTimeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.http().requestTimeout()).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void normalizesHomeToAbsolutePath() {
        JdkmanProperties properties = new JdkmanProperties(Path.of("relative"), null, null);

        assertThat(properties.home().isAbsolute()).isTrue();
    }
}
