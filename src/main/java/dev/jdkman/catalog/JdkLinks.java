package dev.jdkman.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record JdkLinks(
        @JsonProperty("pkg_info_uri") String pkgInfoUri,
        @JsonProperty("pkg_download_redirect") String download) {
}
