package dev.jdkman.config;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.jdkman.archive.ArchiveExtractor;
import dev.jdkman.catalog.DistroCatalog;
import dev.jdkman.catalog.GradleToolCatalog;
import dev.jdkman.catalog.JdkCatalog;
import dev.jdkman.catalog.MavenToolCatalog;
import dev.jdkman.catalog.ToolCatalogRegistry;
import dev.jdkman.doctor.DoctorService;
import dev.jdkman.domain.Platform;
import dev.jdkman.env.EnvStore;
import dev.jdkman.env.GlobalEnv;
import dev.jdkman.env.LinkManager;
import dev.jdkman.env.PathList;
import dev.jdkman.env.ProcessRunner;
import dev.jdkman.env.RegEnvStore;
import dev.jdkman.env.ShellIntegration;
import dev.jdkman.env.SystemEnvStore;
import dev.jdkman.env.SystemProcessRunner;
import dev.jdkman.env.ToolEnv;
import dev.jdkman.env.UnixLinkManager;
import dev.jdkman.env.WindowsLinkManager;
import dev.jdkman.fetch.Downloader;
import dev.jdkman.fetch.HttpFetcher;
import dev.jdkman.install.ChecksumResolver;
import dev.jdkman.install.JdkInstaller;
import dev.jdkman.install.ToolInstaller;
import dev.jdkman.service.EnvironmentService;
import dev.jdkman.store.ConfigStore;
import dev.jdkman.store.JdkStore;
import dev.jdkman.store.JsonFiles;
import dev.jdkman.store.Paths;
import dev.jdkman.store.ToolStore;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties({JdkmanProperties.class, CatalogProperties.class})
public class AppConfig {

    @Bean
    public JsonMapper jsonMapper() {
        return JsonMapper.builder().build();
    }

    @Bean
    public JsonFiles jsonFiles(JsonMapper mapper) {
        return new JsonFiles(mapper);
    }

    @Bean
    public Paths paths(JdkmanProperties properties) {
        return new Paths(properties.home());
    }

    @Bean
    public ConfigStore configStore(Paths paths, JsonFiles json) {
        return new ConfigStore(paths, json);
    }

    @Bean
    public JdkStore jdkStore(Paths paths, JsonFiles json) {
        return new JdkStore(paths, json);
    }

    @Bean
    public ToolStore toolStore(Paths paths, JsonFiles json) {
        return new ToolStore(paths, json);
    }

    @Bean
    public HttpClient httpClient(JdkmanProperties properties) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.http().connectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Bean
    public Downloader downloader(HttpClient httpClient, JdkmanProperties properties) {
        return new Downloader(
                httpClient,
                properties.userAgent(),
                properties.http().requestTimeout(),
                3,
                Duration.ofMillis(500));
    }

    @Bean
    public ArchiveExtractor archiveExtractor() {
        return new ArchiveExtractor();
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public HttpFetcher httpFetcher(
            HttpClient httpClient, JsonMapper mapper, JdkmanProperties properties) {
        return new HttpFetcher(
                httpClient,
                mapper,
                properties.userAgent(),
                properties.http().requestTimeout());
    }

    @Bean
    public VendorConfigStore vendorConfigStore(Paths paths, JsonFiles json) {
        return new VendorConfigStore(paths, json);
    }

    @Bean
    public JdkCatalog jdkCatalog(
            HttpFetcher http,
            HttpClient httpClient,
            JsonMapper mapper,
            JdkmanProperties properties,
            CatalogProperties catalogProperties,
            VendorConfigStore vendorConfigStore) {
        return JdkCatalogFactory.create(
                http, httpClient, mapper, properties, catalogProperties, vendorConfigStore);
    }

    @Bean
    public DistroCatalog distroCatalog(
            Paths paths,
            JsonFiles json,
            JdkCatalog jdkCatalog,
            Clock clock,
            VendorConfigStore vendorConfigStore) {
        return new DistroCatalog(
                paths, json, jdkCatalog, clock, vendorConfigStore.fingerprint());
    }

    @Bean
    public MavenToolCatalog mavenToolCatalog(
            HttpFetcher http, CatalogProperties properties, Clock clock) {
        return new MavenToolCatalog(http, properties, clock);
    }

    @Bean
    public GradleToolCatalog gradleToolCatalog(
            HttpFetcher http, CatalogProperties properties, Clock clock) {
        return new GradleToolCatalog(http, properties, clock);
    }

    @Bean
    public ToolCatalogRegistry toolCatalogRegistry(
            MavenToolCatalog maven, GradleToolCatalog gradle) {
        return new ToolCatalogRegistry(maven, gradle);
    }

    @Bean
    public ChecksumResolver checksumResolver(HttpFetcher http) {
        return new ChecksumResolver(http);
    }

    @Bean
    public JdkInstaller jdkInstaller(
            Paths paths,
            JdkCatalog jdkCatalog,
            Downloader downloader,
            ArchiveExtractor archiveExtractor,
            JsonFiles json,
            Clock clock,
            ChecksumResolver checksumResolver) {
        return new JdkInstaller(
                paths,
                jdkCatalog,
                downloader,
                archiveExtractor,
                json,
                clock,
                checksumResolver);
    }

    @Bean
    public ToolInstaller toolInstaller(
            Paths paths,
            ToolCatalogRegistry catalogs,
            Downloader downloader,
            ArchiveExtractor archiveExtractor,
            JsonFiles json,
            Clock clock,
            ChecksumResolver checksumResolver) {
        return new ToolInstaller(
                paths,
                catalogs,
                downloader,
                archiveExtractor,
                json,
                clock,
                checksumResolver);
    }

    @Bean
    public Platform platform() {
        return Platform.current();
    }

    @Bean
    public PathList pathList(Platform platform) {
        return new PathList(platform.isWindows());
    }

    @Bean
    public ProcessRunner processRunner() {
        return new SystemProcessRunner();
    }

    @Bean
    public LinkManager linkManager(
            Platform platform, ProcessRunner processRunner, PathList pathList) {
        return platform.isWindows()
                ? new WindowsLinkManager(processRunner, pathList)
                : new UnixLinkManager(pathList);
    }

    @Bean
    public EnvStore envStore(Platform platform, ProcessRunner processRunner) {
        return platform.isWindows()
                ? new RegEnvStore(processRunner)
                : new SystemEnvStore();
    }

    @Bean
    public GlobalEnv globalEnv(
            Paths paths, JsonFiles json, LinkManager linkManager, EnvStore envStore, PathList pathList) {
        return new GlobalEnv(paths, json, linkManager, envStore, pathList);
    }

    @Bean
    public ToolEnv toolEnv(
            Paths paths, JsonFiles json, LinkManager linkManager, EnvStore envStore, PathList pathList) {
        return new ToolEnv(paths, json, linkManager, envStore, pathList);
    }

    @Bean
    public ShellIntegration shellIntegration(Paths paths) {
        return new ShellIntegration(paths);
    }

    @Bean
    public EnvironmentService environmentService(
            Paths paths,
            GlobalEnv globalEnv,
            ToolEnv toolEnv,
            ShellIntegration shells,
            PathList pathList,
            Platform platform) {
        return new EnvironmentService(
                paths, globalEnv, toolEnv, shells, pathList, platform);
    }

    @Bean
    public DoctorService doctorService(
            Paths paths,
            ConfigStore configs,
            JdkStore jdks,
            ToolStore tools,
            GlobalEnv globalEnv,
            ToolEnv toolEnv,
            ShellIntegration shells) {
        return new DoctorService(
                paths, configs, jdks, tools, globalEnv, toolEnv, shells, System.getenv());
    }

}
