package dev.jdkman.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.DistroCatalog;
import dev.jdkman.catalog.GradleToolCatalog;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.MavenToolCatalog;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.env.EnvStore;
import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.LinkManager;
import dev.jdkman.env.PathList;
import dev.jdkman.env.ShellIntegration;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.doctor.DoctorService;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.HttpFetcher;
import dev.jdkman.install.ChecksumResolver;
import dev.jdkman.install.JdkInstaller;
import dev.jdkman.install.ToolInstaller;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;
import tools.jackson.databind.json.JsonMapper;

class AppConfigTest {

    @TempDir
    Path tmp;

    @Test
    void wiresStorageBeans() {
        new ApplicationContextRunner()
                .withUserConfiguration(AppConfig.class)
                .withPropertyValues("jdkman.home=" + tmp.resolve("home"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(JsonMapper.class);
                    assertThat(context).hasSingleBean(Paths.class);
                    assertThat(context).hasSingleBean(ConfigStore.class);
                    assertThat(context).hasSingleBean(JdkStore.class);
                    assertThat(context).hasSingleBean(ToolStore.class);
                    assertThat(context).hasSingleBean(Downloader.class);
                    assertThat(context).hasSingleBean(ArchiveExtractor.class);
                    assertThat(context).hasSingleBean(HttpFetcher.class);
                    assertThat(context).hasSingleBean(JdkCatalog.class);
                    assertThat(context).hasSingleBean(DistroCatalog.class);
                    assertThat(context).hasSingleBean(MavenToolCatalog.class);
                    assertThat(context).hasSingleBean(GradleToolCatalog.class);
                    assertThat(context).hasSingleBean(ToolCatalogRegistry.class);
                    assertThat(context).hasSingleBean(ChecksumResolver.class);
                    assertThat(context).hasSingleBean(JdkInstaller.class);
                    assertThat(context).hasSingleBean(ToolInstaller.class);
                    assertThat(context).hasSingleBean(LinkManager.class);
                    assertThat(context).hasSingleBean(EnvStore.class);
                    assertThat(context).hasSingleBean(PathList.class);
                    assertThat(context).hasSingleBean(GlobalEnv.class);
                    assertThat(context).hasSingleBean(ToolEnv.class);
                    assertThat(context).hasSingleBean(ShellIntegration.class);
                    assertThat(context).hasSingleBean(DoctorService.class);
                    assertThat(context.getBean(CatalogProperties.class).foojayBaseUrl())
                            .isEqualTo("https://api.foojay.io");
                    assertThat(context.getBean(Paths.class).home())
                            .isEqualTo(tmp.resolve("home").toAbsolutePath().normalize());
                });
    }
}
