package dev.jdkman.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;

/**
 * Loads the editable vendor list from {@code ~/.jdkman/vendors.json}. The file
 * is created with built-in defaults on first run and is never overwritten when
 * it already exists.
 */
public final class VendorConfigStore {

    private static final Logger LOG = LoggerFactory.getLogger(VendorConfigStore.class);

    private final Paths paths;
    private final JsonFiles json;
    private final VendorConfig config;

    public VendorConfigStore(Paths paths, JsonFiles json) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.json = Objects.requireNonNull(json, "json");
        this.config = load();
    }

    public VendorConfig config() {
        return config;
    }

    public Path file() {
        return paths.vendorsFile();
    }

    public String fingerprint() {
        return config.fingerprint();
    }

    private VendorConfig load() {
        Path file = file();
        if (!Files.isRegularFile(file)) {
            VendorConfig defaults = VendorConfig.defaults();
            try {
                json.writeAtomic(file, defaults);
            } catch (RuntimeException e) {
                LOG.warn("Cannot write default vendor config to {}: {}", file, e.getMessage());
            }
            return defaults;
        }
        try {
            return json.read(file, VendorConfig.class).orElseGet(VendorConfig::defaults);
        } catch (RuntimeException e) {
            LOG.warn("Cannot read vendor config {}: {}. Using built-in defaults.",
                    file, e.getMessage());
            return VendorConfig.defaults();
        }
    }
}
