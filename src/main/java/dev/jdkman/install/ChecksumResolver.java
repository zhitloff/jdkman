package dev.jdkman.install;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;

import dev.jdkman.fetch.Checksum;
import dev.jdkman.fetch.ChecksumSpec;
import dev.jdkman.fetch.HttpFetcher;

/** Resolves inline checksums and checksum files published by vendors. */
public final class ChecksumResolver {

    private static final int CHECKSUM_FILE_LIMIT = 1024 * 1024;

    private final HttpFetcher http;

    public ChecksumResolver(HttpFetcher http) {
        this.http = http;
    }

    public ChecksumSpec resolve(String checksum, String checksumType, String checksumUri)
            throws InstallException {
        String value = checksum == null ? "" : checksum.trim();
        if (!value.isEmpty()) {
            try {
                return new ChecksumSpec(checksumType, value);
            } catch (IllegalArgumentException e) {
                throw new InstallException("invalid checksum: " + e.getMessage(), e);
            }
        }
        if (checksumUri == null || checksumUri.isBlank()) {
            return ChecksumSpec.none();
        }

        try {
            String body = http.getString(URI.create(checksumUri), "text/plain", CHECKSUM_FILE_LIMIT);
            String urlAlgorithm = Checksum.algorithmForUrl(checksumUri);
            for (String field : body.split("\\s+")) {
                if (!Checksum.isHex(field)) {
                    continue;
                }
                if (!urlAlgorithm.isEmpty()
                        && field.length() != Checksum.digestLength(urlAlgorithm)) {
                    continue;
                }
                String algorithm = urlAlgorithm.isEmpty()
                        ? Checksum.inferAlgorithm(field)
                        : urlAlgorithm;
                if (!algorithm.isEmpty()) {
                    return new ChecksumSpec(algorithm, field);
                }
            }
            return ChecksumSpec.none();
        } catch (IOException | RuntimeException e) {
            // A missing checksum file is a warning, not a fatal install error.
            return ChecksumSpec.none();
        }
    }

    public String checksumId(ChecksumSpec spec) {
        if (spec == null || !spec.present()) {
            return "";
        }
        return spec.algorithm().toLowerCase(Locale.ROOT) + ":" + spec.value();
    }
}
