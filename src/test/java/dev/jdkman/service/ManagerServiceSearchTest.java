package dev.jdkman.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

import dev.jdkman.catalog.Distribution;
import dev.jdkman.catalog.DistroCatalog;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.JdkLinks;
import dev.jdkman.catalog.JdkPackage;
import dev.jdkman.catalog.SearchOptions;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.doctor.DoctorService;
import dev.jdkman.domain.Platform;
import dev.jdkman.install.JdkInstaller;
import dev.jdkman.install.ToolInstaller;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;

class ManagerServiceSearchTest {

    private final JdkCatalog catalog = mock(JdkCatalog.class);
    private final DistroCatalog distroCatalog = mock(DistroCatalog.class);
    private final EnvironmentService environment = mock(EnvironmentService.class);

    @Test
    void distroAllSearchesEveryVendor() throws Exception {
        when(environment.platform()).thenReturn(new Platform("macos", "aarch64", "tar.gz"));
        when(distroCatalog.list(false)).thenReturn(List.of(
                vendor("temurin"), vendor("zulu")));
        when(catalog.search(any())).thenAnswer(invocation -> {
            SearchOptions options = invocation.getArgument(0);
            return switch (options.distro()) {
                case "zulu" -> List.of(jdk("zulu", "25.0.5.1"));
                case "temurin" -> List.of(jdk("temurin", "21.0.13.1+2"));
                default -> List.of();
            };
        });

        List<JdkPackage> result = service().searchJdks("", "all", false, false, false).packages();

        assertThat(result).extracting(JdkPackage::distribution)
                .containsExactly("temurin", "zulu");
    }

    @Test
    void distroAllKeepsOtherVendorsWhenOneFails() throws Exception {
        when(environment.platform()).thenReturn(new Platform("macos", "aarch64", "tar.gz"));
        when(distroCatalog.list(false)).thenReturn(List.of(
                vendor("graalvm"), vendor("temurin")));
        when(catalog.search(any())).thenAnswer(invocation -> {
            SearchOptions options = invocation.getArgument(0);
            if ("graalvm".equals(options.distro())) {
                throw new IOException("graalvm is unreachable");
            }
            return List.of(jdk("temurin", "21.0.13.1+2"));
        });

        JdkSearchResult result = service().searchJdks("", "all", false, false, false);

        assertThat(result.packages()).extracting(JdkPackage::distribution)
                .containsExactly("temurin");
        assertThat(result.failedVendors()).containsExactly("graalvm");
    }

    private ManagerService service() {
        return new ManagerService(
                mock(Paths.class),
                mock(ConfigStore.class),
                mock(JdkStore.class),
                mock(ToolStore.class),
                catalog,
                mock(ToolCatalogRegistry.class),
                mock(JdkInstaller.class),
                mock(ToolInstaller.class),
                mock(DoctorService.class),
                distroCatalog,
                environment);
    }

    private static Distribution vendor(String apiParameter) {
        return new Distribution(
                apiParameter, apiParameter, apiParameter, null,
                true, true, true, false, List.of());
    }

    private static JdkPackage jdk(String distribution, String version) {
        return new JdkPackage(
                distribution + ":" + version,
                distribution,
                null,
                version,
                "ga",
                null,
                "jdk",
                "tar.gz",
                "macos",
                null,
                "aarch64",
                distribution + "-" + version + ".tar.gz",
                100L,
                new JdkLinks(null, "https://example.test/" + distribution + ".tar.gz"));
    }
}
