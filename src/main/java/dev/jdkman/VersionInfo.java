package dev.jdkman;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Version information embedded into the build by Maven resource filtering. */
public final class VersionInfo {

    private static final String VERSION = loadVersion();

    private VersionInfo() {
    }

    public static String version() {
        return VERSION;
    }

    public static String runtimeVersion() {
        return Runtime.version().toString();
    }

    public static String versionLine() {
        return "jdkman " + VERSION + " (Java " + Runtime.version().feature() + ")";
    }

    private static String loadVersion() {
        try (InputStream in = VersionInfo.class.getResourceAsStream("/META-INF/jdkman.properties")) {
            if (in == null) {
                return "dev";
            }
            Properties properties = new Properties();
            properties.load(in);
            return properties.getProperty("version", "dev");
        } catch (IOException e) {
            return "dev";
        }
    }
}
