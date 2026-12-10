package dev.jdkman.catalog;

import java.io.IOException;
import java.util.List;

/** JDK build catalog used by the TUI and the installer. */
public interface JdkCatalog {

    List<JdkPackage> search(SearchOptions options) throws IOException;

    JdkDetail detail(String id) throws IOException;

    List<Distribution> distributions() throws IOException;

    /** Drops any short-lived catalog cache before a manual refresh. */
    default void invalidate() {
    }
}
