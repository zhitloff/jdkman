package dev.jdkman.store;

import java.nio.file.Path;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Metadata stored inside an installed JDK directory. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record InstalledJdk(
        @JsonProperty("id") String id,
        @JsonProperty("distro") String distro,
        @JsonProperty("java_version") String javaVersion,
        @JsonProperty("checksum") String checksum,
        @JsonProperty("source") String source,
        @JsonProperty("installed_at") Instant installedAt,
        @JsonIgnore Path path) {

    public InstalledJdk {
        id = blankToNull(id);
        distro = blankToNull(distro);
        javaVersion = blankToNull(javaVersion);
        checksum = blankToNull(checksum);
        source = blankToNull(source);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
