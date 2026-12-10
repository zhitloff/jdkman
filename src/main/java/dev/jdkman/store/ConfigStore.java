package dev.jdkman.store;

/** Loads and saves {@code config.json}. */
public final class ConfigStore {

    public static final String DEFAULT_DISTRO = "temurin";

    private final Paths paths;
    private final JsonFiles json;

    public ConfigStore(Paths paths, JsonFiles json) {
        this.paths = paths;
        this.json = json;
    }

    public Config load() {
        return json.read(paths.configFile(), Config.class).orElseGet(Config::empty);
    }

    public void save(Config config) {
        paths.ensure();
        json.writeAtomic(paths.configFile(), config);
    }

    /** Configured vendor or Temurin when nothing is selected. */
    public String distro() {
        String value = load().distro();
        return value == null || value.isBlank() ? DEFAULT_DISTRO : value;
    }
}
