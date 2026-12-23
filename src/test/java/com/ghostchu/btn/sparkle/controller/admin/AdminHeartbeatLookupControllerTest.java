package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.ApplicationMatch;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.IpMatch;
import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminHeartbeatLookupService;
import com.ghostchu.btn.sparkle.service.IUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminHeartbeatLookupControllerTest {
    private static final String PATH = "/api/admin/heartbeat-lookup";
    private static final String IPS_PATH = "/api/admin/heartbeat-lookup/ips";
    private final UserAppsHeartbeatMapper mapper = mock(UserAppsHeartbeatMapper.class);
    private final IUserService users = mock(IUserService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new AdminHeartbeatLookupController(new AdminHeartbeatLookupService(mapper)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .addInterceptors(new AdminAccessInterceptor(users))
            .build();

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void administratorCanLookUpApplicationsByIpWithBoundedPagination() throws Exception {
        signIn("admin", "admin");
        when(mapper.countMatchingApplications("192.0.2.1")).thenReturn(101L);
        when(mapper.selectMatchingApplications("192.0.2.1", 100, 100)).thenReturn(List.of(
                new ApplicationMatch("btn-app", "App comment", "9007199254740993", "Owner nickname", 1,
                        OffsetDateTime.parse("2026-02-01T11:00Z"))
        ));

        mvc.perform(get(PATH).param("ip", " 192.0.2.1 ").param("page", "2").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records[0].appId").value("btn-app"))
                .andExpect(jsonPath("$.records[0].ownerId").value("9007199254740993"))
                .andExpect(jsonPath("$.records[0].ownerNickname").value("Owner nickname"))
                .andExpect(jsonPath("$.records[0].appSecret").doesNotExist())
                .andExpect(jsonPath("$.records[0].ownerEmail").doesNotExist())
                .andExpect(jsonPath("$.current").value(2))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.total").value(101))
                .andExpect(jsonPath("$.pages").value(2));
    }

    @Test
    void handlesMappedIpv4AndEmptyResults() throws Exception {
        signIn("admin", "admin");
        mvc.perform(get(PATH).param("ip", "::ffff:192.0.2.1/120"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records").isEmpty())
                .andExpect(jsonPath("$.total").value(0));
        verify(mapper).countMatchingApplications("192.0.2.1/24");
        verifyNoMoreInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "localhost", "192.0.2.*", "192.0.2.1/33", "2001:db8::1/129", "fe80::1%eth0",
            "192.0.2.1/", "192.0.2.1/24/24", "192.0.2.1/255.255.255.0", "192.0.2.01"})
    void rejectsInvalidScopesBeforeQuerying(String ip) throws Exception {
        signIn("admin", "admin");
        mvc.perform(get(PATH).param("ip", ip)).andExpect(status().isBadRequest());
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsMissingIpAndInvalidPagination() throws Exception {
        signIn("admin", "admin");
        mvc.perform(get(PATH)).andExpect(status().isBadRequest());
        mvc.perform(get(PATH).param("ip", "192.0.2.1").param("page", "abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user"})
    void checksCurrentRoleBeforeQuerying(String role) throws Exception {
        signIn("admin", role);
        mvc.perform(get(PATH).param("ip", "192.0.2.1")).andExpect(status().isForbidden());
        mvc.perform(get(IPS_PATH).param("appId", "btn-app")).andExpect(status().isForbidden());
        verifyNoInteractions(mapper);
    }

    @Test
    void administratorCanLookUpIpsByAppIdWithBoundedPagination() throws Exception {
        signIn("admin", "admin");
        when(mapper.countMatchingIps("btn-app")).thenReturn(101L);
        when(mapper.selectMatchingIps("btn-app", 100, 100)).thenReturn(List.of(
                new IpMatch("192.0.2.1", "btn-app", "App comment", "9007199254740993", "Owner nickname",
                        OffsetDateTime.parse("2026-02-01T10:00Z"),
                        OffsetDateTime.parse("2026-02-01T11:00Z"))
        ));

        mvc.perform(get(IPS_PATH).param("appId", " btn-app ").param("page", "2").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records[0].ip").value("192.0.2.1"))
                .andExpect(jsonPath("$.records[0].appId").value("btn-app"))
                .andExpect(jsonPath("$.records[0].ownerId").value("9007199254740993"))
                .andExpect(jsonPath("$.records[0].ownerNickname").value("Owner nickname"))
                .andExpect(jsonPath("$.records[0].firstSeenAt").exists())
                .andExpect(jsonPath("$.records[0].lastSeenAt").exists())
                .andExpect(jsonPath("$.current").value(2))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.total").value(101))
                .andExpect(jsonPath("$.pages").value(2));
    }

    @Test
    void handlesEmptyIpResultsForAppId() throws Exception {
        signIn("admin", "admin");
        mvc.perform(get(IPS_PATH).param("appId", "missing-app"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records").isEmpty())
                .andExpect(jsonPath("$.total").value(0));
        verify(mapper).countMatchingIps("missing-app");
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void rejectsBlankOrMissingAppId() throws Exception {
        signIn("admin", "admin");
        mvc.perform(get(IPS_PATH)).andExpect(status().isBadRequest());
        mvc.perform(get(IPS_PATH).param("appId", "   ")).andExpect(status().isBadRequest());
        mvc.perform(get(IPS_PATH).param("appId", "a".repeat(129))).andExpect(status().isBadRequest());
        verifyNoInteractions(mapper);
    }

    private void signIn(String sessionRole, String currentRole) {
        var principal = new SparkleUserDetails(new User().setId(12L).setRole(sessionRole), null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        when(users.getById(12L)).thenReturn(new User().setId(12L).setRole(currentRole));
    }
}
