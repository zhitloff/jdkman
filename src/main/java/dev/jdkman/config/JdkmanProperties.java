package dev.jdkman.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from the {@code jdkman.*} section of application.yml. */
@ConfigurationProperties(prefix = "jdkman")
public record JdkmanProperties(Path home, String userAgent, Http http) {

    public JdkmanProperties {
        if (home == null) {
            home = Path.of(System.getProperty("user.home"), ".jdkman");
        }
        if (userAgent == null || userAgent.isBlank()) {
            userAgent = "jdkman/dev";
        }
        http = http == null ? new Http(Duration.ofSeconds(15), Duration.ofSeconds(60)) : http;
        home = home.toAbsolutePath().normalize();
    }

    public record Http(Duration connectTimeout, Duration requestTimeout) {
        public Http {
            connectTimeout = connectTimeout == null ? Duration.ofSeconds(15) : connectTimeout;
            requestTimeout = requestTimeout == null ? Duration.ofSeconds(60) : requestTimeout;
        }
    }
}
