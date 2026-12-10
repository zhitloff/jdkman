package dev.jdkman.store;

import java.nio.file.Path;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Metadata stored inside an installed Maven or Gradle directory. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record InstalledTool(
        @JsonProperty("tool") String tool,
        @JsonProperty("version") String version,
        @JsonProperty("id") String id,
        @JsonProperty("source") String source,
        @JsonProperty("checksum") String checksum,
        @JsonProperty("installed_at") Instant installedAt,
        @JsonIgnore Path path) {

    public InstalledTool {
        tool = blankToNull(tool);
        version = blankToNull(version);
        id = blankToNull(id);
        source = blankToNull(source);
        checksum = blankToNull(checksum);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
