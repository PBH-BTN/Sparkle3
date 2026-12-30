package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterAudience;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterBuildInfoView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterConfigView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterMetricSetting;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterPerformanceView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlock;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlockType;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarIconItem;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterSupportButton;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.FooterBuildInfoService;
import com.ghostchu.btn.sparkle.service.FooterConfigService;
import com.ghostchu.btn.sparkle.service.FooterMetricsService;
import com.ghostchu.btn.sparkle.service.FooterVisitorService;
import com.ghostchu.btn.sparkle.service.IUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FooterApiControllerTest {
    @Test
    void anonymousVisitorsReceiveSupportImagesInConfiguredOrder() {
        FooterConfigService configService = mock(FooterConfigService.class);
        var buttons = List.of(new FooterSupportButton("支持", "Support", "/support", "/images/a.svg"),
                new FooterSupportButton("爱发电", "Afdian", "https://ifdian.net/a/Ghost_chu", "/images/b.svg"));
        when(configService.get()).thenReturn(new FooterConfigView("", "", FooterAudience.ADMIN,
                "", FooterAudience.ADMIN, List.of(), FooterAudience.ADMIN, FooterAudience.ADMIN,
                FooterAudience.ADMIN, FooterAudience.MODERATOR, List.of(), buttons, List.of()));
        var controller = new FooterApiController(configService, mock(FooterMetricsService.class),
                mock(FooterVisitorService.class), mock(FooterBuildInfoService.class), mock(IUserService.class));
        var response = controller.footer(null, mock(HttpServletRequest.class));
        assertNotNull(response.getBody());
        assertEquals(buttons, response.getBody().supportButtons());
    }

    @Test
    void anonymousVisitorsReceiveRightSidebarBlocksInConfiguredOrder() {
        FooterConfigService configService = mock(FooterConfigService.class);
        var blocks = List.of(
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.BADGE, "afdian", "",
                        "爱发电", "Afdian", "https://ifdian.net/a/Ghost_chu", List.of()),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "",
                        List.of(new FooterRightSidebarIconItem("github", "", "GitHub", "GitHub", "https://github.com/PBH-BTN"))),
                new FooterRightSidebarBlock(FooterRightSidebarBlockType.TEXT, "", "",
                        "开源项目", "Open source", "https://example.com", List.of())
        );
        when(configService.get()).thenReturn(new FooterConfigView("", "", FooterAudience.ADMIN,
                "", FooterAudience.ADMIN, List.of(), FooterAudience.ADMIN, FooterAudience.ADMIN,
                FooterAudience.ADMIN, FooterAudience.MODERATOR, List.of(), List.of(), blocks));
        var controller = new FooterApiController(configService, mock(FooterMetricsService.class),
                mock(FooterVisitorService.class), mock(FooterBuildInfoService.class), mock(IUserService.class));
        var response = controller.footer(null, mock(HttpServletRequest.class));
        assertNotNull(response.getBody());
        assertEquals(blocks, response.getBody().rightSidebarBlocks());
    }

    @Test
    void currentRolesControlAdminOnlyMetricsForAnExistingSession() {
        FooterConfigService configService = mock(FooterConfigService.class);
        FooterMetricsService metricsService = mock(FooterMetricsService.class);
        FooterVisitorService visitorService = mock(FooterVisitorService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        IUserService users = mock(IUserService.class);
        var principal = new SparkleUserDetails(new User().setId(1L).setRole("user"), null);
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "admin", "supporter"}));
        when(configService.get()).thenReturn(new FooterConfigView(
                "",
                "",
                FooterAudience.ADMIN,
                "",
                FooterAudience.ADMIN,
                List.of(),
                FooterAudience.ADMIN,
                FooterAudience.ADMIN,
                FooterAudience.ADMIN,
                FooterAudience.MODERATOR,
                List.of(new FooterMetricSetting("loadAverage", true, FooterAudience.ADMIN)),
                List.of(),
                List.of()
        ));
        when(metricsService.snapshot()).thenReturn(new FooterPerformanceView(
                1.0, 2.0, 3.0,
                10.0, 20.0,
                30L, 40L,
                50.0, 60.0,
                70.0, 80.0,
                90.0, 100.0, 110.0,
                null
        ));

        FooterApiController controller =
                new FooterApiController(configService, metricsService, visitorService, mock(FooterBuildInfoService.class), users);
        var response = controller.footer(principal, request);

        assertNotNull(response.getBody());
        assertNotNull(response.getBody().performance());
        assertEquals(1.0, response.getBody().performance().loadAverage1());

        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "supporter"}));
        assertNull(controller.footer(principal, request).getBody().performance());
    }

    @Test
    void buildInfoRespectsConfiguredAudience() {
        FooterConfigService configService = mock(FooterConfigService.class);
        FooterBuildInfoService buildInfoService = mock(FooterBuildInfoService.class);
        IUserService users = mock(IUserService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        var buildInfo = new FooterBuildInfoView(
                "master",
                "b4e0db30a86487ea975432950bb33469d8f84a0e",
                "b4e0db3",
                OffsetDateTime.of(2026, 12, 29, 12, 14, 50, 0, ZoneOffset.UTC)
        );
        when(buildInfoService.buildInfo()).thenReturn(buildInfo);

        var principal = new SparkleUserDetails(new User().setId(1L).setRole("user"), null);
        FooterApiController controller =
                new FooterApiController(configService, mock(FooterMetricsService.class), mock(FooterVisitorService.class), buildInfoService, users);

        // MODERATOR audience
        when(configService.get()).thenReturn(configWithBuildInfoAudience(FooterAudience.MODERATOR));
        assertNull(controller.footer(null, request).getBody().buildInfo());
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user"}));
        assertNull(controller.footer(principal, request).getBody().buildInfo());
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "moderator"}));
        assertEquals(buildInfo, controller.footer(principal, request).getBody().buildInfo());
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "admin"}));
        assertEquals(buildInfo, controller.footer(principal, request).getBody().buildInfo());

        // ADMIN audience
        when(configService.get()).thenReturn(configWithBuildInfoAudience(FooterAudience.ADMIN));
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "moderator"}));
        assertNull(controller.footer(principal, request).getBody().buildInfo());
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user", "admin"}));
        assertEquals(buildInfo, controller.footer(principal, request).getBody().buildInfo());

        // AUTHENTICATED audience
        when(configService.get()).thenReturn(configWithBuildInfoAudience(FooterAudience.AUTHENTICATED));
        assertNull(controller.footer(null, request).getBody().buildInfo());
        when(users.getById(1L)).thenReturn(new User().setRoles(new String[]{"user"}));
        assertEquals(buildInfo, controller.footer(principal, request).getBody().buildInfo());
    }

    private FooterConfigView configWithBuildInfoAudience(FooterAudience audience) {
        return new FooterConfigView(
                "", "", FooterAudience.ADMIN,
                "", FooterAudience.ADMIN,
                List.of(), FooterAudience.ADMIN,
                FooterAudience.ADMIN, FooterAudience.ADMIN,
                audience,
                List.of(), List.of(), List.of()
        );
    }
}
