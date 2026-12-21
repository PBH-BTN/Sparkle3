package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewEntry;
import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewSection;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import inet.ipaddr.IPAddressString;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IpQueryLabelServiceTest {
    private final RulePreviewService rules = mock(RulePreviewService.class);
    private final UserAppsHeartbeatMapper heartbeats = mock(UserAppsHeartbeatMapper.class);
    private final UserPrivacyService privacy = mock(UserPrivacyService.class);
    private final UserPublicProfileService profiles = new UserPublicProfileService(null, null, privacy);
    private final IpTagService tags = mock(IpTagService.class);
    private final IpQueryLabelService service = new IpQueryLabelService(tags, rules, heartbeats, profiles);
    private final OffsetDateTime since = OffsetDateTime.now();

    @Test
    void customTagsRetainColorAndLegacyText() {
        var address = new IPAddressString("203.0.113.7").getAddress();
        var tag = new com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.IpTag("Example", "#abcdef");
        when(tags.lookup(List.of("203.0.113.7"))).thenReturn(java.util.Map.of("203.0.113.7", List.of(tag)));
        var label = service.labels(address, since).getFirst();
        assertEquals("ip_tag", label.type());
        assertEquals("#abcdef", label.color());
        assertEquals("Example", label.text());
    }

    @Test
    void matchesAllRuleSourcesAndAddsSeparateBypassLabel() {
        when(rules.ipSections(true)).thenReturn(List.of(
                new RulePreviewSection("ip_denylist", List.of(
                        new RulePreviewEntry("concurrent-download", null, "# comment\n203.0.113.0/24"),
                        new RulePreviewEntry("manual", "示例", "203.0.113.5 - 203.0.113.9 , 100 , test"),
                        new RulePreviewEntry("overdownload", null, "203.0.113.5 - 203.0.113.9 , 200 , test"),
                        new RulePreviewEntry("random-identity", null, "bad ip\n2001:db8::1")
                )),
                new RulePreviewSection("ip_allowlist", List.of(
                        new RulePreviewEntry("btn-bypass", null, "203.0.113.7 # private metadata")
                )),
                new RulePreviewSection("ip_permissivelist", List.of(
                        new RulePreviewEntry("geoip-permissive", null, "203.0.113.7 # Sparkle3 GeoIP 宽容 | CN 广东省")
                ))
        ));

        var labels = service.labels(new IPAddressString("203.0.113.7/32").getAddress(), since);
        assertEquals(List.of("IP 黑名单->并发下载分析", "IP 黑名单->示例",
                        "IP 允许列表->BTN Bypass 用户应用", "BTN Bypass",
                        "IP 宽容列表->GeoIP 宽容列表"),
                labels.stream().map(IpQueryLabelService.Label::text).toList());
    }

    @Test
    void onlyUsesThePublicNickname() {
        var network = new IPAddressString("203.0.113.7/32").getAddress();
        var user = new User().setId(2L).setNickname("PrivateName");
        when(heartbeats.selectLatestUserInScope(network.toCanonicalString(), since)).thenReturn(user);
        var defaults = UserPrivacySettings.defaults(2L);
        when(privacy.get(2L)).thenReturn(defaults);
        assertEquals("BTN用户->Pri*******e", service.labels(network, since).getFirst().text());

        when(privacy.get(2L)).thenReturn(new UserPrivacySettings(2L, defaults.avatarVisibility(),
                UsernameVisibility.FULL, defaults.pointsVisibility(), true, defaults.lifetimeTrafficVisibility()));
        assertEquals("BTN用户->PrivateName", service.labels(network, since).getFirst().text());

        var subnet = new IPAddressString("203.0.113.0/24").getAddress();
        when(heartbeats.selectLatestUserInScope(subnet.toCanonicalString(), since)).thenReturn(user);
        assertEquals("BTN用户", service.labels(subnet, since).getFirst().text());

        user.setNicknameModerationStatus("PENDING");
        assertEquals("BTN用户", service.labels(network, since).getFirst().text());
    }
}
