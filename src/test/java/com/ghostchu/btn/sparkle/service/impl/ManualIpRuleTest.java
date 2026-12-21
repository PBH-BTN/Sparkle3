package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.controller.admin.AdminRuleController;
import com.ghostchu.btn.sparkle.entity.Rule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ManualIpRuleTest {
    @Test
    void tagsAnnotateEveryAddressAndOnlyJoinTheDenylist() {
        var service = new RuleServiceImpl() {
            @Override
            public List<Rule> getRulesByType(String type) {
                return "ip_tag".equals(type)
                        ? List.of(new Rule().setCategory("示例").setContent("192.0.2.1\n2001:db8::/48"))
                        : List.of();
            }
        };
        var admin = new AdminRuleController(service);
        String expected = """
                # [Sparkle3 IP标签] 示例
                192.0.2.1
                # [Sparkle3 IP标签] 示例
                2001:db8::/48""";
        assertEquals(expected, admin.generatedDenyList("ip_tag"));
        assertEquals(expected, admin.generatedDenyList("ip_denylist"));
        assertEquals(expected, service.getContent());
        assertEquals("", service.manualIpList("ip_permissivelist"));
    }

    @Test
    void everyAddressHasAnAdjacentCategoryInBothPreviewsAndDownloads() {
        var service = new RuleServiceImpl() {
            @Override
            public List<Rule> getRulesByType(String type) {
                if ("ip_tag".equals(type)) return List.of();
                return List.of(
                        new Rule().setCategory("A").setContent("192.0.2.1\r\n \r\n# note\r\n 2001:db8::/56 \n"),
                        new Rule().setCategory("B").setContent("198.51.100.0/24\n2001:db8::1"));
            }
        };
        var admin = new AdminRuleController(service);
        String expected = """
                # [Sparkle3 手动规则] A
                192.0.2.1
                # note
                # [Sparkle3 手动规则] A
                2001:db8::/56
                # [Sparkle3 手动规则] B
                198.51.100.0/24
                # [Sparkle3 手动规则] B
                2001:db8::1""";
        assertEquals(expected, admin.generatedDenyList("ip_denylist"));
        assertEquals(expected, admin.generatedDenyList("ip_permissivelist"));
        assertEquals(expected, service.getIpDenyList());
        assertEquals(expected, service.getContent());
        assertEquals(expected, new ManualIpPermissiveListRuleProvider(service).getContent());
    }
}
