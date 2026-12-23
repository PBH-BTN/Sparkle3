package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.entity.UserappsHeartbeat;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.IUserappsHeartbeatService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserApplicationApiControllerTest {
    @Test
    void bypassDetailsRequireTheApplicationOwner() throws Exception {
        var apps = mock(IUserappService.class);
        var bypass = mock(com.ghostchu.btn.sparkle.service.UserApplicationBypassService.class);
        var controller = new UserApplicationApiController(
                apps,
                mock(IUserappsHeartbeatService.class),
                bypass,
                mock(RuleSubscriptionService.class)
        );
        var principal = mock(SparkleUserDetails.class);
        when(principal.getUserId()).thenReturn(10L);
        var app = new Userapp().setOwner(10L).setAppId("own");
        when(apps.getUserAppByAppId("own")).thenReturn(app);
        when(bypass.list(app)).thenReturn(List.of());
        assertEquals(List.of(), controller.bypassIps("own", principal));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> controller.bypassIps("own", null));
        when(apps.getUserAppByAppId("other")).thenReturn(new Userapp().setOwner(11L));
        assertThrows(com.ghostchu.btn.sparkle.exception.AccessDeniedException.class,
                () -> controller.bypassIps("other", principal));
        verify(bypass).list(app);
        org.mockito.Mockito.verifyNoMoreInteractions(bypass);
    }

    @Test
    void listsOnlyCurrentIpsForActiveBypassApplications() {
        IUserappService userappService = mock(IUserappService.class);
        IUserappsHeartbeatService heartbeatService = mock(IUserappsHeartbeatService.class);
        SparkleUserDetails principal = mock(SparkleUserDetails.class);
        when(principal.getUserId()).thenReturn(10L);

        OffsetDateTime now = OffsetDateTime.now();
        Userapp activeBypass = new Userapp()
                .setId(1L)
                .setAppId("active")
                .setBtnBypass(true)
                .setLastUserAgent("PeerBanHelper/9.0.0")
                .setCreatedAt(now);
        Userapp bannedBypass = new Userapp()
                .setId(2L)
                .setAppId("banned")
                .setBtnBypass(true)
                .setBannedAt(now)
                .setCreatedAt(now.minusMinutes(1));
        Userapp regular = new Userapp()
                .setId(3L)
                .setAppId("regular")
                .setBtnBypass(false)
                .setLastUserAgent("pbh-golang/1.2.3")
                .setCreatedAt(now.minusMinutes(2));
        when(userappService.getUserAppsByUserId(10L))
                .thenReturn(List.of(activeBypass, bannedBypass, regular));
        when(heartbeatService.fetchHeartBeatsByUserAppIdsInTimeRange(
                anyCollection(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class)
        )).thenReturn(List.of(
                new UserappsHeartbeat()
                        .setUserappId(1L)
                        .setIp(InetAddress.ofLiteral("192.0.2.10"))
                        .setFirstSeenAt(now.minusMinutes(5))
                        .setLastSeenAt(now),
                new UserappsHeartbeat()
                        .setUserappId(1L)
                        .setIp(InetAddress.ofLiteral("2001:db8::10"))
                        .setFirstSeenAt(now.minusMinutes(4))
                        .setLastSeenAt(now),
                new UserappsHeartbeat()
                        .setUserappId(3L)
                        .setIp(InetAddress.ofLiteral("198.51.100.7"))
                        .setFirstSeenAt(now.minusMinutes(3))
                        .setLastSeenAt(now)
        ));

        UserApplicationApiController controller = new UserApplicationApiController(
                userappService,
                heartbeatService,
                mock(com.ghostchu.btn.sparkle.service.UserApplicationBypassService.class),
                mock(RuleSubscriptionService.class)
        );
        var result = controller.list(principal);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<Long>> appIds =
                ArgumentCaptor.forClass(java.util.Collection.class);
        verify(heartbeatService).fetchHeartBeatsByUserAppIdsInTimeRange(
                appIds.capture(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class)
        );
        assertEquals(List.of(1L, 2L, 3L), List.copyOf(appIds.getValue()));
        var activeDto = result.stream().filter(item -> item.getId() == 1L).findFirst().orElseThrow();
        assertEquals(List.of("192.0.2.10", "2001:db8:0:0:0:0:0:10"), activeDto.getExemptIps());
        assertEquals(List.of("192.0.2.10", "2001:db8:0:0:0:0:0:10"), activeDto.getHeartbeatIps());
        assertEquals("PeerBanHelper/9.0.0", activeDto.getLastUserAgent());

        var regularDto = result.stream().filter(item -> item.getId() == 3L).findFirst().orElseThrow();
        assertEquals(List.of(), regularDto.getExemptIps());
        assertEquals(List.of("198.51.100.7"), regularDto.getHeartbeatIps());
        assertEquals("pbh-golang/1.2.3", regularDto.getLastUserAgent());

        result.stream().filter(item -> item.getId() != 1L)
                .forEach(item -> assertEquals(List.of(), item.getExemptIps()));
    }

    @Test
    void updatesOwnedApplicationCommentAndRuleSubscription() throws Exception {
        IUserappService userappService = mock(IUserappService.class);
        IUserappsHeartbeatService heartbeatService = mock(IUserappsHeartbeatService.class);
        RuleSubscriptionService subscriptionService = mock(RuleSubscriptionService.class);
        SparkleUserDetails principal = mock(SparkleUserDetails.class);
        when(principal.getUserId()).thenReturn(10L);

        Userapp existing = new Userapp().setId(5L).setOwner(10L).setAppId("app-5").setComment("Old");
        Userapp updated = new Userapp()
                .setId(5L)
                .setOwner(10L)
                .setAppId("app-5")
                .setComment("Renamed")
                .setUseManagedRules(false)
                .setRuleFilterMode("WHITELIST")
                .setRuleFilterSets(List.of("ip_denylist:overdownload"));
        when(userappService.getUserAppByAppId("app-5")).thenReturn(existing);
        when(userappService.updateUserApplication(
                5L,
                "Renamed",
                false,
                "WHITELIST",
                List.of("ip_denylist:overdownload")
        )).thenReturn(updated);

        UserApplicationApiController controller = new UserApplicationApiController(
                userappService,
                heartbeatService,
                mock(com.ghostchu.btn.sparkle.service.UserApplicationBypassService.class),
                subscriptionService
        );
        var dto = controller.update(
                "app-5",
                new UserApplicationApiController.UpdateUserApplicationRequest(
                        "  Renamed  ",
                        false,
                        "whitelist",
                        List.of("ip_denylist:overdownload", "ip_denylist:overdownload")
                ),
                principal
        );

        assertEquals("Renamed", dto.getComment());
        assertFalse(dto.getUseManagedRules());
        assertEquals("WHITELIST", dto.getRuleFilterMode());
        assertEquals(List.of("ip_denylist:overdownload"), dto.getRuleFilterSets());
    }
}
