package dev.jdkman.catalog;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import dev.jdkman.config.CatalogProperties;
import dev.jdkman.fetch.FetchException;
import dev.jdkman.fetch.HttpFetcher;

/** Maven Central metadata catalog. */
public final class MavenToolCatalog implements ToolCatalog {

    private static final String GROUP_PATH = "/org/apache/maven/apache-maven";
    private static final int METADATA_LIMIT = 16 * 1024 * 1024;
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(10);

    private final HttpFetcher http;
    private final CatalogProperties properties;
    private final Clock clock;
    private final Duration ttl;

    private CacheEntry cache;

    public MavenToolCatalog(HttpFetcher http, CatalogProperties properties, Clock clock) {
        this(http, properties, clock, DEFAULT_TTL);
    }

    public MavenToolCatalog(
            HttpFetcher http, CatalogProperties properties, Clock clock, Duration ttl) {
        this.http = http;
        this.properties = properties;
        this.clock = clock;
        this.ttl = ttl;
    }

    @Override
    public synchronized List<ToolVersion> catalog() throws IOException {
        Instant now = clock.instant();
        if (cache != null && now.isBefore(cache.expires())) {
            return cache.versions();
        }

        String metadataUrl = properties.mavenBaseUrl() + GROUP_PATH + "/maven-metadata.xml";
        String xml = http.getString(URI.create(metadataUrl), "application/xml", METADATA_LIMIT);
        List<String> rawVersions = parseVersions(xml);
        List<ToolVersion> versions = new ArrayList<>(rawVersions.size());
        for (String raw : rawVersions) {
            versions.add(toVersion(raw));
        }

        List<ToolVersion> sorted = ToolVersions.sort(versions);
        cache = new CacheEntry(now.plus(ttl), sorted);
        return sorted;
    }

    private ToolVersion toVersion(String version) {
        String filename = "apache-maven-" + version + "-bin.zip";
        String download = properties.mavenBaseUrl() + GROUP_PATH + "/"
                + CatalogSupport.encodePath(version) + "/" + filename;
        return new ToolVersion(
                version,
                channelForMaven(version),
                download,
                download + ".sha512",
                null,
                "sha512",
                filename,
                null);
    }

    static List<String> parseVersions(String xml) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);

        List<String> versions = new ArrayList<>();
        try (StringReader reader = new StringReader(xml)) {
            XMLStreamReader stream = factory.createXMLStreamReader(reader);
            try {
                while (stream.hasNext()) {
                    int event = stream.next();
                    if (event == XMLStreamConstants.START_ELEMENT
                            && "version".equals(stream.getLocalName())) {
                        String value = stream.getElementText().trim();
                        if (!value.isEmpty()) {
                            versions.add(value);
                        }
                    }
                }
            } finally {
                stream.close();
            }
        } catch (XMLStreamException e) {
            throw new FetchException("cannot parse Maven metadata", e, false);
        }
        return List.copyOf(versions);
    }

    static String channelForMaven(String version) {
        String lower = version == null ? "" : version.toLowerCase(Locale.ROOT);
        for (String marker : List.of("alpha", "beta", "rc-", "-rc", "snapshot", "milestone", "-m")) {
            if (lower.contains(marker)) {
                return "pre-release";
            }
        }
        return "stable";
    }

    private record CacheEntry(Instant expires, List<ToolVersion> versions) {
    }
}
