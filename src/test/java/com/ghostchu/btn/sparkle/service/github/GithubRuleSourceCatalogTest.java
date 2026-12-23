package com.ghostchu.btn.sparkle.service.github;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagOption;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GithubRuleSourceCatalogTest {
    @Test
    void combinesSelectedSourcesInCatalogOrderAndDeduplicatesRepeatedSelection() {
        IPDenyListRuleProvider untrusted = mock(IPDenyListRuleProvider.class);
        when(untrusted.getContent()).thenReturn("# untrusted\n1.1.1.1");
        IPDenyListRuleProvider overdownload = mock(IPDenyListRuleProvider.class);
        when(overdownload.getContent()).thenReturn("# overdownload\n2.2.2.2");

        IPPermissiveListRuleProvider geoIpPermissive = mock(IPPermissiveListRuleProvider.class);
        when(geoIpPermissive.getContent()).thenReturn("3.3.3.3 # Sparkle3 GeoIP 宽容 | CN");

        GithubRuleSourceCatalog catalog = new GithubRuleSourceCatalog(
                Map.of(
                        "analyseRuleUnTrustVoteServiceImpl", untrusted,
                        "analyseRuleOverDownloadServiceImpl", overdownload
                ),
                Map.<String, IPAllowListRuleProvider>of(),
                Map.of("geoIpPermissiveService", geoIpPermissive)
        );

        String content = catalog.combineContent(List.of(
                "overdownload",
                "untrusted-vote",
                "overdownload",
                "geoip-permissive"
        ));

        assertEquals(
                "# untrusted\n1.1.1.1\n\n# overdownload\n2.2.2.2\n\n3.3.3.3 # Sparkle3 GeoIP 宽容 | CN\n",
                content
        );
        assertTrue(catalog.isAvailable("untrusted-vote"));
        assertTrue(catalog.isAvailable("geoip-permissive"));
        assertFalse(catalog.isAvailable("btnbypass-userapps"));
    }

    @Test
    void formatsIpTagManualAndSubscribedMembersWithExpectedComments() {
        IpTagMapper ipTagMapper = mock(IpTagMapper.class);
        when(ipTagMapper.listApprovedOptions()).thenReturn(List.of(
                new UserTagOption(12L, "阿里云", "#165DFF", 3L, "数据中心", null),
                new UserTagOption(15L, "未知节点", "#00B42A", null, null, null)
        ));
        when(ipTagMapper.find(12L)).thenReturn(
                new TagInfo(12L, "阿里云", "#165DFF", 4L, true, 3L, null, 3L, "数据中心", null, null)
        );
        when(ipTagMapper.activeManualMembers(12L)).thenReturn(List.of("192.0.2.1/32"));
        when(ipTagMapper.subscribedMembers(12L)).thenReturn(List.of("198.51.100.0/24", "203.0.113.0/24"));

        when(ipTagMapper.find(15L)).thenReturn(
                new TagInfo(15L, "未知节点", "#00B42A", 1L, false, 1L, null, null, null, null, null)
        );
        when(ipTagMapper.activeManualMembers(15L)).thenReturn(List.of("10.0.0.0/8"));
        when(ipTagMapper.subscribedMembers(15L)).thenReturn(List.of());

        GithubRuleSourceCatalog catalog = new GithubRuleSourceCatalog(
                Map.of(),
                Map.of(),
                Map.of(),
                ipTagMapper
        );

        assertTrue(catalog.sourceIds().contains("ip-tag:12"));
        assertTrue(catalog.isAvailable("ip-tag:12"));
        assertEquals(
                """
                # [Sparkle3 IP标签] 数据中心-阿里云
                192.0.2.1/32
                # [Sparkle3 IP标签] 数据中心-阿里云 (三方订阅)
                198.51.100.0/24
                # [Sparkle3 IP标签] 数据中心-阿里云 (三方订阅)
                203.0.113.0/24

                # [Sparkle3 IP标签] 未知节点
                10.0.0.0/8
                """,
                catalog.combineContent(List.of("ip-tag:12", "ip-tag:15"))
        );
    }
}
