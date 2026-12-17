package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService.GenerationStatus;
import com.ghostchu.btn.sparkle.service.btn.AdminBtnConfigService;
import com.ghostchu.btn.sparkle.service.btn.BtnConfigCatalog;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminGeoIpPermissiveControllerTest {
    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void updatesModuleAndDeliverySwitchesIndependently() throws Exception {
        GeoIpPermissiveService service = mock(GeoIpPermissiveService.class);
        AnalyseModuleConfigService moduleConfig = mock(AnalyseModuleConfigService.class);
        AnalyseModuleScheduler scheduler = mock(AnalyseModuleScheduler.class);
        BtnRuntimeConfigService runtimeConfig = mock(BtnRuntimeConfigService.class);
        AdminBtnConfigService adminBtnConfig = mock(AdminBtnConfigService.class);

        GenerationStatus idle = new GenerationStatus(false, null, null, 0, 1, 2, 3, "MANUAL", 7L, null);
        when(service.status()).thenReturn(idle);
        when(service.requestRefresh(7L)).thenReturn(idle);
        when(moduleConfig.isEnabled(GeoIpPermissiveService.MODULE_ID)).thenReturn(true);
        when(runtimeConfig.booleanValue("ruleIpPermissivelist", "enabled")).thenReturn(false);

        var principal = new SparkleUserDetails(new User().setId(7L).setRole("admin"), null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities())
        );

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminGeoIpPermissiveController(
                        service, moduleConfig, scheduler, runtimeConfig, adminBtnConfig))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(put("/api/admin/geoip-permissive/toggles")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/admin/geoip-permissive/toggles")
                        .contentType("application/json")
                        .content("{\"moduleEnabled\":true,\"deliveryEnabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moduleEnabled").value(true))
                .andExpect(jsonPath("$.deliveryEnabled").value(false));

        verify(adminBtnConfig).updateGroup(
                "rule-delivery",
                Map.of(BtnConfigCatalog.key("ruleIpPermissivelist", "enabled"), "false"),
                7L
        );
        verify(moduleConfig).update(GeoIpPermissiveService.MODULE_ID, Map.of("enabled", "true"), 7L);
        verify(scheduler).refreshSchedules();
        verify(service).requestRefresh(7L);

        mvc.perform(put("/api/admin/geoip-permissive/toggles")
                        .contentType("application/json")
                        .content("{\"moduleEnabled\":false}"))
                .andExpect(status().isOk());

        verify(moduleConfig).update(GeoIpPermissiveService.MODULE_ID, Map.of("enabled", "false"), 7L);
        verify(service, never()).requestRefresh(null);
    }
}
