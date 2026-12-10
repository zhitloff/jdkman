package dev.jdkman.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import dev.jdkman.domain.JavaVersion;

/** One downloadable build returned by Foojay /packages. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JdkPackage(
        @JsonProperty("id") String id,
        @JsonProperty("distribution") String distribution,
        @JsonProperty("major_version") Integer majorVersion,
        @JsonProperty("java_version") String javaVersion,
        @JsonProperty("release_status") String releaseStatus,
        @JsonProperty("term_of_support") String termOfSupport,
        @JsonProperty("package_type") String packageType,
        @JsonProperty("archive_type") String archiveType,
        @JsonProperty("operating_system") String os,
        @JsonProperty("lib_c_type") String libC,
        @JsonProperty("architecture") String arch,
        @JsonProperty("filename") String filename,
        @JsonProperty("size") Long size,
        @JsonProperty("links") JdkLinks links) {

    public int major() {
        if (majorVersion != null && majorVersion > 0) {
            return majorVersion;
        }
        return JavaVersion.parse(javaVersion).major();
    }

    public long sizeOrZero() {
        return size == null ? 0 : size;
    }
}
