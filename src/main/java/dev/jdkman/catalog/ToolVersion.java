package dev.jdkman.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One downloadable Maven or Gradle release. */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ToolVersion(
        @JsonProperty("version") String version,
        @JsonProperty("channel") String channel,
        @JsonProperty("download_url") String downloadUrl,
        @JsonProperty("checksum_url") String checksumUrl,
        @JsonProperty("checksum") String checksum,
        @JsonProperty("checksum_type") String checksumType,
        @JsonProperty("filename") String filename,
        @JsonProperty("released_at") String releasedAt) {

    public ToolVersion {
        channel = channel == null || channel.isBlank() ? "stable" : channel;
    }

    public boolean stable() {
        return "stable".equalsIgnoreCase(channel);
    }
}
