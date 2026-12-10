package dev.jdkman.catalog;

import java.io.IOException;
import java.util.List;

/** Release catalog for one build tool. */
public interface ToolCatalog {

    List<ToolVersion> catalog() throws IOException;
}
