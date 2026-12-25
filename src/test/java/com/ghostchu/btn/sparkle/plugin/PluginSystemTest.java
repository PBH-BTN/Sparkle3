package com.ghostchu.btn.sparkle.plugin;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ghostchu.btn.sparkle.controller.admin.AdminPluginController;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.plugin.api.PluginAdminHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginContext;
import com.ghostchu.btn.sparkle.plugin.api.PluginDescriptor;
import com.ghostchu.btn.sparkle.plugin.api.PluginHttpResponse;
import com.ghostchu.btn.sparkle.plugin.api.PluginMenuItem;
import com.ghostchu.btn.sparkle.plugin.api.ReadOnlyIpTagProvider;
import com.ghostchu.btn.sparkle.plugin.api.SparklePlugin;
import com.ghostchu.btn.sparkle.plugin.api.SwarmIngestionListener;
import com.ghostchu.btn.sparkle.plugin.runtime.ManagedPlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginFlywayRunner;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginProperties;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.IpTagCache;
import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.ReadOnlyIpTagRegistry;
import com.ghostchu.btn.sparkle.service.RulePreviewService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.SwarmIngestionEventBus;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.NamedRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginSystemTest {

    public static class SampleTestPlugin implements SparklePlugin {
        static final AtomicBoolean DISABLED = new AtomicBoolean(false);
        static final CopyOnWriteArrayList<String> SEEN_IPS = new CopyOnWriteArrayList<>();

        @Override
        public void onEnable(PluginContext context) {
            DISABLED.set(false);
            SEEN_IPS.clear();

            context.registerDenyListProvider(new SampleDenyProvider());
            context.registerReadOnlyIpTagProvider(new SampleReadOnlyTagProvider());
            context.registerSwarmIngestionListener((appId, userId, rows) -> {
                for (SwarmTracker row : rows) {
                    if (row.getPeerIp() != null) {
                        SEEN_IPS.add(row.getPeerIp().getHostAddress());
                    }
                }
            });
            context.registerAdminMenu(List.of(
                    new PluginMenuItem("settings", "设置", "Settings", "icon-settings", 20),
                    new PluginMenuItem("overview", "概览", "Overview", "icon-dashboard", 10)
            ));
            context.registerAdminHttpHandler(req -> {
                if ("GET".equals(req.method()) && "/ping".equals(req.path())) {
                    return PluginHttpResponse.okJson("{\"pong\":true,\"admin\":" + req.administrator() + "}");
                }
                if ("POST".equals(req.method()) && "/echo".equals(req.path())) {
                    return PluginHttpResponse.okJson(req.bodyAsString());
                }
                return PluginHttpResponse.notFound("Unknown route: " + req.path());
            });
        }

        @Override
        public void onDisable() {
            DISABLED.set(true);
        }

        private static final class SampleDenyProvider implements IPDenyListRuleProvider, NamedRuleProvider {
            @Override
            public String getSourceId() {
                return "sample-plugin-deny";
            }

            @Override
            public String getDisplayName() {
                return "Sample Plugin Denylist";
            }

            @Override
            public String getVersion() {
                return "v-sample-1";
            }

            @Override
            public String getContent() {
                return "# sample plugin\n198.51.100.42";
            }
        }

        private static final class SampleReadOnlyTagProvider implements ReadOnlyIpTagProvider {
            @Override
            public boolean isEnabled() {
                return true;
            }

            @Override
            public TagDefinition getDefinition() {
                return new TagDefinition(
                        "sample-plugin:badpeer",
                        "自动化探测",
                        "BadPeer",
                        "#F53F3F",
                        "icon-bug",
                        1L,
                        OffsetDateTime.now(ZoneOffset.UTC)
                );
            }

            @Override
            public Map<String, List<ResolvedTag>> lookup(Collection<String> addresses) {
                if (addresses.contains("198.51.100.42")) {
                    return Map.of("198.51.100.42", List.of(
                            new ResolvedTag("自动化探测", "BadPeer", "#F53F3F", "icon-bug")
                    ));
                }
                return Map.of();
            }
        }
    }

    @Test
    void loadsPluginJarAndIntegratesProvidersTagsSwarmAndAdminEndpoints(@TempDir Path tempDir) throws Exception {
        Path jarPath = tempDir.resolve("sample-plugin.jar");
        createPluginJar(jarPath, "sample-plugin", SampleTestPlugin.class);

        PluginProperties props = new PluginProperties();
        props.setEnabled(true);
        props.setDirectory(tempDir.toString());

        RuleProviderRegistry ruleRegistry = new RuleProviderRegistry(List.of(), List.of(), List.of());
        ReadOnlyIpTagRegistry tagRegistry = new ReadOnlyIpTagRegistry(List.of());
        TaskStatusService taskStatusService = new TaskStatusService(new MockEnvironment());
        SwarmIngestionEventBus swarmBus = new SwarmIngestionEventBus(taskStatusService);
        RuleSnapshotCache snapshotCache = mock(RuleSnapshotCache.class);
        ApplicationContext appContext = mock(ApplicationContext.class);

        PluginManager manager = new PluginManager(
                props,
                appContext,
                null,
                null,
                null,
                null,
                null,
                taskStatusService,
                null,
                snapshotCache,
                ruleRegistry,
                tagRegistry,
                swarmBus
        );

        manager.loadAllPlugins();

        List<ManagedPlugin> loaded = manager.listPlugins();
        assertThat(loaded).hasSize(1);
        ManagedPlugin plugin = loaded.getFirst();
        assertThat(plugin.getState()).isEqualTo(PluginState.ENABLED);
        assertThat(plugin.isHasUi()).isTrue();
        assertThat(plugin.getMenuItems()).extracting(PluginMenuItem::id).containsExactly("overview", "settings");

        // 1. Rule provider integration
        assertThat(ruleRegistry.denyListProviders()).hasSize(1);
        assertThat(RuleSubscriptionService.providerSource(ruleRegistry.denyListProviders().getFirst()))
                .isEqualTo("sample-plugin-deny");
        assertThat(ruleRegistry.findDisplayName("sample-plugin-deny")).isEqualTo("Sample Plugin Denylist");
        verify(snapshotCache).evictAll();

        IRuleService ruleService = mock(IRuleService.class);
        when(ruleService.getRulesByType(any())).thenReturn(List.of());
        when(ruleService.list(any(Wrapper.class))).thenReturn(List.of());
        RulePreviewService previewService = new RulePreviewService(ruleRegistry, ruleService);
        var preview = previewService.preview();
        var denySection = preview.sections().stream()
                .filter(s -> "ip_denylist".equals(s.type()))
                .findFirst()
                .orElseThrow();
        assertThat(denySection.entries())
                .anyMatch(e -> "sample-plugin-deny".equals(e.source()) && e.content().contains("198.51.100.42"));

        RuleSubscriptionService subscriptionService = new RuleSubscriptionService(ruleRegistry, ruleService);
        assertThat(subscriptionService.listSelectableRulesets())
                .anyMatch(rs -> "ip_denylist:sample-plugin-deny".equals(rs.key()));

        // 2. Read-only IP tag integration
        IpTagMapper mapper = mock(IpTagMapper.class);
        when(mapper.lookup(any())).thenReturn(List.of());
        IpTagCache cache = mock(IpTagCache.class);
        IpTagService ipTagService = new IpTagService(mapper, cache, mock(ApplicationEventPublisher.class));
        ReflectionTestUtils.setField(ipTagService, "readOnlyIpTagRegistry", tagRegistry);

        var tagMap = ipTagService.lookup(List.of("198.51.100.42", "203.0.113.9"));
        assertThat(tagMap).containsKey("198.51.100.42");
        assertThat(tagMap.get("198.51.100.42")).hasSize(1);
        assertThat(tagMap.get("198.51.100.42").getFirst().name()).isEqualTo("BadPeer");
        assertThat(ipTagService.listReadOnlyProviders()).hasSize(1);
        assertThat(ipTagService.listReadOnlyProviders().getFirst().categoryName()).isEqualTo("自动化探测");

        // 3. Swarm ingestion event delivery
        SwarmTracker row = new SwarmTracker().setPeerIp(InetAddress.ofLiteral("198.51.100.42"));
        swarmBus.dispatchAsync(1L, 2L, List.of(row));
        long deadline = System.currentTimeMillis() + 3000;
        while (SampleTestPlugin.SEEN_IPS.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertThat(SampleTestPlugin.SEEN_IPS).containsExactly("198.51.100.42");

        // 4. AdminPluginController endpoints & asset path traversal defense
        AdminPluginController controller = new AdminPluginController(manager);
        var listResp = controller.listPlugins();
        assertThat(listResp.enabled()).isTrue();
        assertThat(listResp.plugins()).hasSize(1);
        assertThat(listResp.plugins().getFirst().menus()).hasSize(2);

        MockHttpServletRequest assetReq = new MockHttpServletRequest("GET", "/api/admin/plugins/sample-plugin/assets/index.html");
        var assetResp = controller.serveAsset("sample-plugin", assetReq);
        assertThat(new String(assetResp.getBody(), StandardCharsets.UTF_8)).contains("Sample Plugin UI");
        MockHttpServletRequest traversalReq = new MockHttpServletRequest("GET", "/api/admin/plugins/sample-plugin/assets/../META-INF/sparkle-plugin.json");
        assertThatThrownBy(() -> controller.serveAsset("sample-plugin", traversalReq))
                .isInstanceOf(ResponseStatusException.class);

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/admin/plugins/sample-plugin/api/ping");
        getReq.setAttribute(AdminAccessInterceptor.ADMINISTRATOR, Boolean.TRUE);
        var proxyGet = controller.proxyGet("sample-plugin", getReq, null);
        assertThat(proxyGet.getStatusCode().value()).isEqualTo(200);
        assertThat(new String(proxyGet.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"pong\":true,\"admin\":true}");

        MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/api/admin/plugins/sample-plugin/api/echo");
        postReq.setContent("{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8));
        var proxyPost = controller.proxyPost("sample-plugin", postReq, null);
        assertThat(new String(proxyPost.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"hello\":\"world\"}");

        // 5. Shutdown cleanly unregisters everything
        manager.shutdownAll();
        assertThat(SampleTestPlugin.DISABLED.get()).isTrue();
        assertThat(ruleRegistry.denyListProviders()).isEmpty();
        assertThat(tagRegistry.listProviders()).isEmpty();
        assertThat(swarmBus.hasListeners()).isFalse();
    }

    @Test
    void recordsFailedStateForInvalidJarWithoutCrashingLoader(@TempDir Path tempDir) throws Exception {
        Path badJar = tempDir.resolve("broken-plugin.jar");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(badJar))) {
            jos.putNextEntry(new JarEntry("README.txt"));
            jos.write("not a valid plugin".getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
        }

        PluginProperties props = new PluginProperties();
        props.setDirectory(tempDir.toString());
        PluginManager manager = new PluginManager(
                props,
                mock(ApplicationContext.class),
                null, null, null, null, null,
                new TaskStatusService(new MockEnvironment()),
                null,
                null,
                new RuleProviderRegistry(List.of(), List.of(), List.of()),
                new ReadOnlyIpTagRegistry(List.of()),
                new SwarmIngestionEventBus()
        );

        manager.loadAllPlugins();
        assertThat(manager.listPlugins()).hasSize(1);
        assertThat(manager.listPlugins().getFirst().getState()).isEqualTo(PluginState.FAILED);
        assertThat(manager.listPlugins().getFirst().getErrorMessage()).contains("sparkle-plugin.json");
    }

    @Test
    void sanitizesPluginFlywayHistoryTableName() {
        assertThat(PluginFlywayRunner.historyTableName("qbt-badpeers-detector"))
                .isEqualTo("flyway_schema_history_plugin_qbt_badpeers_detector");
        String longId = "a".repeat(80);
        assertThat(PluginFlywayRunner.historyTableName(longId).length()).isLessThanOrEqualTo(63);
    }

    public static class HostDemoService {
        public String describe() {
            return "sparkle3-host-bean";
        }
    }

    public static class PluginHelperService {
        private final HostDemoService hostService;
        private final PluginDescriptor descriptor;

        public PluginHelperService(HostDemoService hostService, PluginDescriptor descriptor) {
            this.hostService = hostService;
            this.descriptor = descriptor;
        }

        public String summary() {
            return descriptor.id() + "@" + hostService.describe();
        }
    }

    @Configuration
    public static class SpringAutowiredPlugin implements SparklePlugin {
        static final AtomicBoolean POST_CONSTRUCT_CALLED = new AtomicBoolean(false);
        static final AtomicBoolean PRE_DESTROY_CALLED = new AtomicBoolean(false);
        static volatile String OBSERVED_SUMMARY = null;
        static volatile String OBSERVED_VALUE = null;

        @Autowired
        private HostDemoService hostService;

        @Autowired
        private PluginContext pluginContext;

        @Autowired
        private PluginDescriptor descriptor;

        @Value("${sparkle.test.plugin-banner:missing}")
        private String banner;

        @Bean
        public PluginHelperService pluginHelperService(HostDemoService hostService, PluginDescriptor descriptor) {
            return new PluginHelperService(hostService, descriptor);
        }

        @Bean
        public IPDenyListRuleProvider autoDenyProvider() {
            return new IPDenyListRuleProvider() {
                @Override
                public String getVersion() {
                    return "v-spring-1";
                }

                @Override
                public String getContent() {
                    return "198.51.100.77";
                }
            };
        }

        @Bean
        public ReadOnlyIpTagProvider autoTagProvider() {
            return new ReadOnlyIpTagProvider() {
                @Override
                public boolean isEnabled() {
                    return true;
                }

                @Override
                public TagDefinition getDefinition() {
                    return new TagDefinition(
                            "spring-plugin:auto",
                            "SpringAuto",
                            "AutoBean",
                            "#165DFF",
                            null,
                            1L,
                            OffsetDateTime.now(ZoneOffset.UTC)
                    );
                }

                @Override
                public Map<String, List<ResolvedTag>> lookup(Collection<String> addresses) {
                    return Map.of();
                }
            };
        }

        @Bean
        public SwarmIngestionListener autoSwarmListener() {
            return (appId, userId, rows) -> {
            };
        }

        @Bean
        public PluginAdminHttpHandler autoHttpHandler(PluginHelperService helper) {
            return req -> PluginHttpResponse.okJson("{\"summary\":\"" + helper.summary() + "\"}");
        }

        @PostConstruct
        void init() {
            POST_CONSTRUCT_CALLED.set(true);
        }

        @PreDestroy
        void destroy() {
            PRE_DESTROY_CALLED.set(true);
        }

        @Override
        public void onEnable(PluginContext context) {
            PluginHelperService helper = pluginContext.getBean(PluginHelperService.class);
            OBSERVED_SUMMARY = helper.summary() + ":" + hostService.describe() + ":" + descriptor.id();
            OBSERVED_VALUE = banner;
        }
    }

    @Test
    void supportsSpringChildApplicationContextAutowiredHostAndPluginBeans(@TempDir Path tempDir) throws Exception {
        SpringAutowiredPlugin.POST_CONSTRUCT_CALLED.set(false);
        SpringAutowiredPlugin.PRE_DESTROY_CALLED.set(false);
        SpringAutowiredPlugin.OBSERVED_SUMMARY = null;
        SpringAutowiredPlugin.OBSERVED_VALUE = null;

        Path jarPath = tempDir.resolve("spring-autowired-plugin.jar");
        createPluginJar(jarPath, "spring-autowired-plugin", SpringAutowiredPlugin.class);

        AnnotationConfigApplicationContext parentCtx = new AnnotationConfigApplicationContext();
        parentCtx.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("test-props", Map.of("sparkle.test.plugin-banner", "hello-spring-plugin"))
        );
        parentCtx.registerBean(HostDemoService.class);
        parentCtx.refresh();

        try {
            PluginProperties props = new PluginProperties();
            props.setEnabled(true);
            props.setDirectory(tempDir.toString());

            RuleProviderRegistry ruleRegistry = new RuleProviderRegistry(List.of(), List.of(), List.of());
            ReadOnlyIpTagRegistry tagRegistry = new ReadOnlyIpTagRegistry(List.of());
            TaskStatusService taskStatusService = new TaskStatusService(new MockEnvironment());
            SwarmIngestionEventBus swarmBus = new SwarmIngestionEventBus(taskStatusService);

            PluginManager manager = new PluginManager(
                    props,
                    parentCtx,
                    null, null, null, null, null,
                    taskStatusService,
                    null,
                    null,
                    ruleRegistry,
                    tagRegistry,
                    swarmBus
            );

            manager.loadAllPlugins();

            ManagedPlugin loaded = manager.getPlugin("spring-autowired-plugin").orElseThrow();
            assertThat(loaded.getState()).isEqualTo(PluginState.ENABLED);
            assertThat(loaded.getPluginApplicationContext()).isNotNull();
            assertThat(loaded.getPluginApplicationContext().isActive()).isTrue();
            assertThat(SpringAutowiredPlugin.POST_CONSTRUCT_CALLED.get()).isTrue();
            assertThat(SpringAutowiredPlugin.OBSERVED_SUMMARY)
                    .isEqualTo("spring-autowired-plugin@sparkle3-host-bean:sparkle3-host-bean:spring-autowired-plugin");
            assertThat(SpringAutowiredPlugin.OBSERVED_VALUE).isEqualTo("hello-spring-plugin");

            // Auto-discovered Spring beans should be registered without manual context.register*() calls
            assertThat(ruleRegistry.denyListProviders()).hasSize(1);
            assertThat(ruleRegistry.denyListProviders().getFirst().getContent()).contains("198.51.100.77");
            assertThat(tagRegistry.listProviders()).hasSize(1);
            assertThat(tagRegistry.listProviders().getFirst().categoryName()).isEqualTo("SpringAuto");
            assertThat(swarmBus.hasListeners()).isTrue();

            AdminPluginController controller = new AdminPluginController(manager);
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/admin/plugins/spring-autowired-plugin/api/info");
            req.setAttribute(AdminAccessInterceptor.ADMINISTRATOR, Boolean.TRUE);
            var resp = controller.proxyGet("spring-autowired-plugin", req, null);
            assertThat(resp.getStatusCode().value()).isEqualTo(200);
            assertThat(new String(resp.getBody(), StandardCharsets.UTF_8))
                    .isEqualTo("{\"summary\":\"spring-autowired-plugin@sparkle3-host-bean\"}");

            manager.shutdownAll();
            assertThat(SpringAutowiredPlugin.PRE_DESTROY_CALLED.get()).isTrue();
            assertThat(loaded.getPluginApplicationContext()).isNull();
            assertThat(ruleRegistry.denyListProviders()).isEmpty();
            assertThat(tagRegistry.listProviders()).isEmpty();
            assertThat(swarmBus.hasListeners()).isFalse();
        } finally {
            parentCtx.close();
        }
    }

    private static void createPluginJar(Path jarPath, String pluginId, Class<?> mainClass) throws IOException {
        String descriptor = """
                {
                  "id": "%s",
                  "name": "Sample Plugin",
                  "version": "1.0.0",
                  "description": "Unit test plugin",
                  "author": "Test",
                  "mainClass": "%s"
                }
                """.formatted(pluginId, mainClass.getName());
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(jarPath))) {
            jos.putNextEntry(new JarEntry(PluginManager.DESCRIPTOR_PATH));
            jos.write(descriptor.getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();

            jos.putNextEntry(new JarEntry("plugin-ui/" + pluginId + "/index.html"));
            jos.write("<!doctype html><html><body>Sample Plugin UI</body></html>".getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();

            String classResource = mainClass.getName().replace('.', '/') + ".class";
            try (InputStream in = mainClass.getClassLoader().getResourceAsStream(classResource)) {
                if (in != null) {
                    jos.putNextEntry(new JarEntry(classResource));
                    jos.write(in.readAllBytes());
                    jos.closeEntry();
                }
            }
        }
    }
}
