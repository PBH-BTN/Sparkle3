package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpDenyListBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpPermissiveListBtnModule;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.impl.RuleServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.UserappConfigServiceImpl;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PingRuleIpControllerTest {

    @Test
    void servesPermissiveListWithVersionCheckAndClearsWhenDisabled() throws Exception {
        PingRuleIpController controller = new PingRuleIpController();
        BtnRuntimeConfigService configService = mock(BtnRuntimeConfigService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        IPPermissiveListRuleProvider provider = mock(IPPermissiveListRuleProvider.class);

        when(provider.getVersion()).thenReturn("v1");
        when(provider.getContent()).thenReturn("192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省");
        when(configService.booleanValue("ruleIpPermissivelist", "powCaptcha")).thenReturn(false);
        when(configService.booleanValue("ruleIpPermissivelist", "enabled")).thenReturn(true);

        ReflectionTestUtils.setField(controller, "configService", configService);
        ReflectionTestUtils.setField(controller, "request", request);
        ReflectionTestUtils.setField(controller, "pointAwardContext", mock(PointAwardContext.class));
        ReflectionTestUtils.setField(controller, "ipPermissiveListRuleProviders", List.of(provider));

        var firstResponse = controller.ipPermissiveList("initial");
        assertEquals(HttpStatus.OK, firstResponse.getStatusCode());
        assertEquals("192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省", firstResponse.getBody());
        String version = firstResponse.getHeaders().getFirst("X-BTN-ContentVersion");

        var unchangedResponse = controller.ipPermissiveList(version);
        assertEquals(HttpStatus.NO_CONTENT, unchangedResponse.getStatusCode());
        assertEquals(version, unchangedResponse.getHeaders().getFirst("X-BTN-ContentVersion"));

        when(configService.booleanValue("ruleIpPermissivelist", "enabled")).thenReturn(false);
        var disabledResponse = controller.ipPermissiveList(version);
        assertEquals(HttpStatus.OK, disabledResponse.getStatusCode());
        assertEquals("", disabledResponse.getBody());
        String disabledVersion = disabledResponse.getHeaders().getFirst("X-BTN-ContentVersion");
        assertNotEquals(version, disabledVersion);

        var disabledUnchanged = controller.ipPermissiveList(disabledVersion);
        assertEquals(HttpStatus.NO_CONTENT, disabledUnchanged.getStatusCode());
    }

    @Test
    void filtersDenyListAccordingToUserApplicationBlacklistAndWhitelist() throws Exception {
        PingRuleIpController controller = new PingRuleIpController();
        BtnRuntimeConfigService configService = mock(BtnRuntimeConfigService.class);
        when(configService.booleanValue("ruleIpDenylist", "powCaptcha")).thenReturn(false);

        RuleServiceImpl manualProvider = new RuleServiceImpl() {
            @Override
            public List<Rule> getRulesByType(String type) {
                if ("ip_denylist".equals(type)) {
                    return List.of(
                            new Rule().setCategory("aria2 刷流").setContent("49.79.241.0/24"),
                            new Rule().setCategory("PCDN Filler (IP)").setContent("58.253.117.0/24")
                    );
                }
                return List.of();
            }
        };
        IPDenyListRuleProvider dynamicProvider = new IPDenyListRuleProvider() {
            @Override
            public String getVersion() {
                return "dyn-v1";
            }

            @Override
            public String getContent() {
                return "203.0.113.0/24";
            }
        };

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-BTN-AppID", "app-1");
        request.addHeader("X-BTN-AppSecret", "secret-1");

        Userapp blacklistApp = new Userapp()
                .setId(1L)
                .setOwner(10L)
                .setAppId("app-1")
                .setUseManagedRules(false)
                .setRuleFilterMode("BLACKLIST")
                .setRuleFilterSets(List.of("ip_denylist:manual:aria2 刷流"));
        IUserappService userappService = mock(IUserappService.class);
        when(userappService.loginViaCredential(eq("app-1"), eq("secret-1"), any(), any(InetAddress.class), any()))
                .thenReturn(blacklistApp);

        ReflectionTestUtils.setField(controller, "configService", configService);
        ReflectionTestUtils.setField(controller, "request", request);
        ReflectionTestUtils.setField(controller, "userappService", userappService);
        ReflectionTestUtils.setField(controller, "pointsService", mock(PointsService.class));
        ReflectionTestUtils.setField(controller, "pointAwardContext", mock(PointAwardContext.class));
        ReflectionTestUtils.setField(controller, "ruleService", (IRuleService) manualProvider);
        ReflectionTestUtils.setField(controller, "ipDenyListRuleProviders", List.of(manualProvider, dynamicProvider));

        var blacklistResp = controller.ipDenyList("");
        String blacklistBody = String.valueOf(blacklistResp.getBody());
        assertFalse(blacklistBody.contains("49.79.241.0/24"));
        assertTrue(blacklistBody.contains("58.253.117.0/24"));
        assertTrue(blacklistBody.contains("203.0.113.0/24"));

        blacklistApp.setRuleFilterMode("WHITELIST")
                .setRuleFilterSets(List.of("ip_denylist:manual:aria2 刷流"));
        var whitelistResp = controller.ipDenyList("");
        String whitelistBody = String.valueOf(whitelistResp.getBody());
        assertTrue(whitelistBody.contains("49.79.241.0/24"));
        assertFalse(whitelistBody.contains("58.253.117.0/24"));
        assertFalse(whitelistBody.contains("203.0.113.0/24"));
        assertNotEquals(
                blacklistResp.getHeaders().getFirst("X-BTN-ContentVersion"),
                whitelistResp.getHeaders().getFirst("X-BTN-ContentVersion")
        );
    }

    @Test
    void omitsPermissiveAbilityFromBtnConfigWhenDisabled() {
        BtnRuntimeConfigService configService = mock(BtnRuntimeConfigService.class);
        when(configService.intValue("protocol", "minProtocolVersion")).thenReturn(20);
        when(configService.intValue("protocol", "maxProtocolVersion")).thenReturn(20);
        when(configService.text("captchaPow", "endpoint")).thenReturn("{rooturl}/ping/captcha/createSession");

        IpDenyListBtnModule denyModule = new IpDenyListBtnModule();
        IpPermissiveListBtnModule permissiveModule = new IpPermissiveListBtnModule();
        ReflectionTestUtils.setField(denyModule, "configService", configService);
        ReflectionTestUtils.setField(permissiveModule, "configService", configService);

        UserappConfigServiceImpl userappConfigService = new UserappConfigServiceImpl();
        ReflectionTestUtils.setField(userappConfigService, "btnAbilities", List.of(denyModule, permissiveModule));
        ReflectionTestUtils.setField(userappConfigService, "configService", configService);

        when(configService.booleanValue("ruleIpPermissivelist", "enabled")).thenReturn(false);
        var disabledConfig = userappConfigService.configLoggedInUserapp(new Userapp());
        assertTrue(disabledConfig.getAbility().containsKey("ip_denylist"));
        assertFalse(disabledConfig.getAbility().containsKey("ip_permissivelist"));

        when(configService.booleanValue("ruleIpPermissivelist", "enabled")).thenReturn(true);
        var enabledConfig = userappConfigService.configLoggedInUserapp(new Userapp());
        assertTrue(enabledConfig.getAbility().containsKey("ip_permissivelist"));
    }
}
