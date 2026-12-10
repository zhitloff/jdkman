package dev.jdkman.catalog;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One vendor listed by Foojay /distributions. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Distribution(
        @JsonProperty("name") String name,
        @JsonProperty("api_parameter") String apiParameter,
        @JsonProperty("vendor") String vendor,
        @JsonProperty("official_uri") String officialUri,
        @JsonProperty("maintained") Boolean maintained,
        @JsonProperty("available") Boolean available,
        @JsonProperty("build_of_openjdk") Boolean buildOfOpenJdk,
        @JsonProperty("build_of_graalvm") Boolean buildOfGraalVm,
        @JsonProperty("synonyms") List<String> synonyms) {

    public Distribution {
        synonyms = synonyms == null ? List.of() : List.copyOf(synonyms);
    }

    public boolean maintainedEnabled() {
        return Boolean.TRUE.equals(maintained);
    }

    public boolean availableEnabled() {
        return Boolean.TRUE.equals(available);
    }
}
