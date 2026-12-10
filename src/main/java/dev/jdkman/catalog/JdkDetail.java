package dev.jdkman.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Extra information returned by Foojay /ids/{id}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JdkDetail(
        @JsonProperty("filename") String filename,
        @JsonProperty("direct_download_uri") String directDownloadUri,
        @JsonProperty("checksum") String checksum,
        @JsonProperty("checksum_type") String checksumType,
        @JsonProperty("checksum_uri") String checksumUri,
        @JsonProperty("signature_uri") String signatureUri) {
}
