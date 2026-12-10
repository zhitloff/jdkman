package dev.jdkman.store;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Persisted user configuration. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record Config(
        @JsonProperty("default") String defaultJdk,
        @JsonProperty("distro") String distro,
        @JsonProperty("tools") Map<String, String> tools) {

    public Config {
        tools = tools == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(tools));
    }

    public static Config empty() {
        return new Config(null, null, Map.of());
    }

    public Config withDefault(String id) {
        return new Config(id, distro, tools);
    }

    public Config withoutDefault() {
        return new Config(null, distro, tools);
    }

    public Config withDistro(String value) {
        return new Config(defaultJdk, value, tools);
    }

    public Config withTool(String tool, String version) {
        Map<String, String> copy = new LinkedHashMap<>(tools);
        copy.put(tool, version);
        return new Config(defaultJdk, distro, copy);
    }

    public Config withoutTool(String tool) {
        Map<String, String> copy = new LinkedHashMap<>(tools);
        copy.remove(tool);
        return new Config(defaultJdk, distro, copy);
    }

    public String toolVersion(String tool) {
        return tools.get(tool);
    }
}
