package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpDenyListBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpPermissiveListBtnModule;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.impl.UserappConfigServiceImpl;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
