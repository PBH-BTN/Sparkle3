package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.impl.RuleServiceImpl;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RulePreviewServiceTest {
    @Test
    void resolvesCglibProxiesToProviderSource() {
        GeoIpCityBlacklistService target =
                new GeoIpCityBlacklistService(
                        null,
                        null,
                        null,
                        mock(TaskStatusService.class)
                );
        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.setProxyTargetClass(true);
        RulePreviewService service =
                new RulePreviewService(List.of(), List.of(), List.of(), null);

        assertEquals(
                "geoip-city-blacklist",
                service.providerSource(proxyFactory.getProxy())
        );

        GeoIpPermissiveService permissiveTarget =
                new GeoIpPermissiveService(
                        null,
                        null,
                        null,
                        null,
                        null,
                        mock(TaskStatusService.class)
                );
        ProxyFactory permissiveProxyFactory = new ProxyFactory(permissiveTarget);
        permissiveProxyFactory.setProxyTargetClass(true);
        assertEquals(
                "geoip-permissive",
                service.providerSource(permissiveProxyFactory.getProxy())
        );
    }

    @Test
    void keepsEmptyProvidersVisible() {
        RulePreviewService service =
                new RulePreviewService(List.of(), List.of(), List.of(), null);
        IPDenyListRuleProvider emptyProvider = new IPDenyListRuleProvider() {
            @Override
            public String getVersion() {
                return null;
            }

            @Override
            public String getContent() {
                return null;
            }
        };

        var entries = service.providerEntries(List.of(emptyProvider));

        assertTrue(entries.size() == 1);
        assertEquals("", entries.getFirst().content());
    }

    @Test
    void previewIncludesManualSummaryAndSplitManualCategories() {
        RuleServiceImpl manualProvider = mock(RuleServiceImpl.class);
        when(manualProvider.getContent()).thenReturn(
                "# [Sparkle3 手动规则] aria2 刷流\n49.79.241.0/24\n# [Sparkle3 手动规则] PCDN Filler (IP)\n58.253.117.0/24"
        );
        when(manualProvider.getRulesByType("ip_denylist")).thenReturn(List.of(
                new Rule().setCategory("aria2 刷流").setContent("49.79.241.0/24"),
                new Rule().setCategory("PCDN Filler (IP)").setContent("58.253.117.0/24")
        ));
        when(manualProvider.getRulesByType("ip_tag")).thenReturn(List.of());
        when(manualProvider.getRulesByType("ip_tag_allowlist")).thenReturn(List.of());
        when(manualProvider.getRulesByType("ip_permissivelist")).thenReturn(List.of());
        when(manualProvider.getRulesByType("ip_tag_permissivelist")).thenReturn(List.of());
        when(manualProvider.list(any(Wrapper.class))).thenReturn(List.of());

        RulePreviewService service = new RulePreviewService(
                List.of(manualProvider),
                List.of(),
                List.of(),
                manualProvider
        );

        var response = service.preview();
        var denyEntries = response.sections().stream()
                .filter(section -> "ip_denylist".equals(section.type()))
                .findFirst()
                .orElseThrow()
                .entries();

        assertEquals(3, denyEntries.size());
        assertEquals("manual-summary", denyEntries.get(0).source());
        assertNull(denyEntries.get(0).category());
        assertEquals("manual", denyEntries.get(1).source());
        assertEquals("aria2 刷流", denyEntries.get(1).category());
        assertEquals("49.79.241.0/24", denyEntries.get(1).content());
        assertEquals("manual", denyEntries.get(2).source());
        assertEquals("PCDN Filler (IP)", denyEntries.get(2).category());
        assertEquals("58.253.117.0/24", denyEntries.get(2).content());
    }
}
