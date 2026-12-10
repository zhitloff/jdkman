package dev.jdkman.config;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.jdkman.catalog.AdoptiumJdkCatalog;
import dev.jdkman.catalog.AutoJdkCatalog;
import dev.jdkman.catalog.Distribution;
import dev.jdkman.catalog.FoojayFallbackJdkCatalog;
import dev.jdkman.catalog.FoojayJdkCatalog;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.VendorCatalogFactory;
import dev.jdkman.catalog.VendorDefinition;
import dev.jdkman.domain.DistroAliases;
import dev.jdkman.fetch.HttpFetcher;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the configured {@link JdkCatalog}: Foojay, a single vendor catalog or
 * the auto-routing catalog over the vendors from {@code vendors.json}.
 */
public final class JdkCatalogFactory {

    private static final Logger LOG = LoggerFactory.getLogger(JdkCatalogFactory.class);

    private static final Duration VENDOR_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration ALIAS_TIMEOUT = Duration.ofSeconds(3);
    private static final int VENDOR_RETRIES = 3;
    private static final int ALIAS_RETRIES = 2;
    private static final Duration RETRY_DELAY = Duration.ofMillis(300);

    private JdkCatalogFactory() {
    }

    public static JdkCatalog create(
            HttpFetcher http,
            HttpClient httpClient,
            JsonMapper mapper,
            JdkmanProperties properties,
            CatalogProperties catalogProperties,
            VendorConfigStore vendorConfigStore) {
        HttpFetcher adoptiumHttp = fetcher(
                httpClient, mapper, properties, VENDOR_TIMEOUT, VENDOR_RETRIES);
        HttpFetcher vendorHttp = fetcher(
                httpClient, mapper, properties, VENDOR_TIMEOUT, VENDOR_RETRIES);
        HttpFetcher aliasHttp = fetcher(
                httpClient, mapper, properties, ALIAS_TIMEOUT, ALIAS_RETRIES);
        String githubToken = githubToken();
        HttpFetcher githubHttp = githubToken.isBlank()
                ? vendorHttp
                : fetcher(httpClient, mapper, properties, VENDOR_TIMEOUT, VENDOR_RETRIES,
                        Map.of("Authorization", "Bearer " + githubToken));

        FoojayJdkCatalog foojay = new FoojayJdkCatalog(http, catalogProperties);
        if (CatalogProperties.PROVIDER_FOOJAY.equals(catalogProperties.jdkProvider())) {
            return foojay;
        }

        VendorConfig config = vendorConfigStore.config();
        Map<String, JdkCatalog> direct = new LinkedHashMap<>();
        Map<String, JdkCatalog> byPrefix = new LinkedHashMap<>();
        Map<String, Distribution> distributions = new LinkedHashMap<>();
        JdkCatalog adoptiumCatalog = null;
        for (VendorDefinition definition : config.vendors()) {
            if (!definition.valid()) {
                LOG.warn("Skipping invalid vendor definition: {}", definition.distribution());
                continue;
            }
            JdkCatalog catalog;
            try {
                catalog = VendorCatalogFactory.create(
                        definition,
                        adoptiumHttp,
                        vendorHttp,
                        aliasHttp,
                        githubHttp,
                        config.githubApiBaseUrl());
            } catch (RuntimeException e) {
                LOG.warn("Skipping vendor {}: {}",
                        definition.distribution(), e.getMessage());
                continue;
            }
            if ("github".equals(definition.type())) {
                catalog = new FoojayFallbackJdkCatalog(
                        catalog, foojay, definition.distribution());
            }
            direct.putIfAbsent(definition.distribution(), catalog);
            for (String alias : definition.aliases()) {
                String key = DistroAliases.apiValue(alias);
                if (!key.isEmpty()) {
                    direct.putIfAbsent(key, catalog);
                }
            }
            byPrefix.putIfAbsent(definition.idPrefix(), catalog);
            distributions.putIfAbsent(definition.distribution(), definition.toDistribution());
            if ("adoptium".equals(definition.type())) {
                adoptiumCatalog = catalog;
            }
        }

        if (CatalogProperties.PROVIDER_ADOPTIUM.equals(catalogProperties.jdkProvider())) {
            return adoptiumCatalog == null
                    ? new AdoptiumJdkCatalog(adoptiumHttp, catalogProperties)
                    : adoptiumCatalog;
        }
        if (direct.isEmpty()) {
            return foojay;
        }
        return new AutoJdkCatalog(
                direct,
                byPrefix,
                foojay,
                config.defaultDistribution(),
                new ArrayList<>(distributions.values()));
    }

    private static HttpFetcher fetcher(
            HttpClient httpClient,
            JsonMapper mapper,
            JdkmanProperties properties,
            Duration requestTimeout,
            int retries) {
        return fetcher(httpClient, mapper, properties, requestTimeout, retries, Map.of());
    }

    private static HttpFetcher fetcher(
            HttpClient httpClient,
            JsonMapper mapper,
            JdkmanProperties properties,
            Duration requestTimeout,
            int retries,
            Map<String, String> headers) {
        return new HttpFetcher(
                httpClient,
                mapper,
                properties.userAgent(),
                requestTimeout,
                retries,
                RETRY_DELAY,
                headers);
    }

    private static String githubToken() {
        String token = System.getenv("JDKMAN_GITHUB_TOKEN");
        if (token == null || token.isBlank()) {
            token = System.getenv("GITHUB_TOKEN");
        }
        return token == null ? "" : token.trim();
    }
}
