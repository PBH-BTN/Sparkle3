package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.ModuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentDetail;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentRevisionView;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentRow;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentUpdateRequest;
import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.entity.AiModerationJob;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.ai.AiModerationService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentAdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminModeratorAccessTest {
    private final IUserService users = mock(IUserService.class);

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/admin/ban-submissions, 200",
            "HEAD, /api/admin/ban-submissions/ranking, 200",
            "DELETE, /api/admin/ban-submissions, 403",
            "GET, /api/admin/users/moderation, 200",
            "POST, /api/admin/users/moderation/42/ban, 200",
            "GET, /api/admin/users, 403",
            "POST, /api/admin/users, 403",
            "PUT, /api/admin/users/42, 403",
            "POST, /api/admin/users/42/ban, 403",
            "POST, /api/admin/users/42/points, 403",
            "DELETE, /api/admin/users/42, 403",
            "GET, /api/admin/tasks, 200",
            "POST, /api/admin/tasks/member-platform-sync/run, 403",
            "POST, /api/admin/modules/points-dynamic/run, 403",
            "GET, /api/admin/userapps, 200",
            "POST, /api/admin/userapps/42/ban, 200",
            "POST, /api/admin/userapps, 403",
            "PUT, /api/admin/userapps/42, 403",
            "POST, /api/admin/userapps/42/reset-secret, 403",
            "DELETE, /api/admin/userapps/42, 403",
            "GET, /api/admin/github-sync, 200",
            "POST, /api/admin/github-sync/run, 200",
            "POST, /api/admin/github-sync/targets/42/run, 200",
            "POST, /api/admin/github-sync/targets, 403",
            "PUT, /api/admin/github-sync/settings, 403",
            "PUT, /api/admin/github-sync/targets/42, 403",
            "DELETE, /api/admin/github-sync/targets/42, 403",
            "GET, /api/admin/ai-moderation, 403",
            "PUT, /api/admin/ai-moderation/comments, 403",
            "POST, /api/admin/ai-moderation/comments/requeue, 403",
            "POST, /api/admin/ai-moderation/jobs/retry, 403",
            "POST, /api/admin/ip-query-comments, 403",
            "DELETE, /api/admin/ip-query-comments/42, 200",
            "POST, /api/admin/ip-query-comments/42/restore, 200",
            "POST, /api/admin/ip-query-comments/42/reaudit, 200",
            "GET, /api/admin/client-features, 200",
            "PUT, /api/admin/client-features, 200",
            "DELETE, /api/admin/client-features, 403",
            "GET, /api/admin/ip-tags, 200",
            "GET, /api/admin/ip-tags/1, 403",
            "POST, /api/admin/ip-tags, 200",
            "POST, /api/admin/ip-tags/1/members, 200",
            "POST, /api/admin/ip-tags/1/refresh, 403",
            "PUT, /api/admin/ip-tags/1, 403",
            "DELETE, /api/admin/ip-tags/1, 403",
            "POST, /api/admin/ban-ranking/query, 403",
            "POST, /api/admin/ban-ranking/rules/coverage, 200",
            "POST, /api/admin/ban-ranking/rules, 200",
            "POST, /api/admin/ban-ranking/rules/42, 200",
            "POST, /api/admin/ban-ranking/export/42, 403",
            "POST, /api/admin/ban-ranking/rules/other, 403",
            "DELETE, /api/admin/ban-ranking/rules/42, 403",
            "GET, /api/admin/geoip-permissive, 403",
            "PUT, /api/admin/geoip-permissive/toggles, 403",
            "GET, /api/admin/tasks-preview, 403"
    })
    void moderatorsAreAuthorizedByCurrentRoleAndRequestMethod(String method, String path, int expected) throws Exception {
        signIn("moderator");
        var mvc = mvc(new AdminApiStub());
        var httpMethod = HttpMethod.valueOf(method);

        mvc.perform(request(httpMethod, path)).andExpect(status().is(expected));
        signIn("admin");
        mvc.perform(request(httpMethod, path)).andExpect(status().isOk());
    }

    @Test
    void moderatorCanReviewButCannotEditACommentOrReadAuthorAndEditorMetadata() throws Exception {
        signIn("moderator");
        var comments = mock(IpQueryCommentAdminService.class);
        var comment = new AdminCommentRow(42, "192.0.2.0/24", null, "23", "author", "/avatar",
                "Example comment", 3, "APPROVED", null, 1, "192.0.2.1", "private agent", false, false,
                null, null, null, null);
        var revision = new AdminCommentRevisionView(3, "Example comment", "APPROVED", null, "23", "author",
                "192.0.2.1", "private agent", null);
        when(comments.update(eq(12L), eq(42L), any(), anyString(), anyString()))
                .thenReturn(new AdminCommentDetail(comment, List.of(revision)));
        var mvc = mvc(new AdminIpQueryCommentController(comments));
        String path = "/api/admin/ip-query-comments/42";

        mvc.perform(put(path).contentType("application/json")
                        .content("{\"revision\":3,\"moderationStatus\":\"APPROVED\",\"content\":\"new text\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(path).contentType("application/json").content("{\"moderationStatus\":\"APPROVED\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(comments);

        mvc.perform(put(path).contentType("application/json").header("User-Agent", "test")
                        .content("{\"revision\":3,\"moderationStatus\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comment.content").value("Example comment"))
                .andExpect(jsonPath("$.comment.authorUserId").value("23"))
                .andExpect(jsonPath("$.comment.authorNickname").doesNotExist())
                .andExpect(jsonPath("$.comment.authorIp").doesNotExist())
                .andExpect(jsonPath("$.comment.authorUserAgent").doesNotExist())
                .andExpect(jsonPath("$.revisions[0].editorIp").doesNotExist())
                .andExpect(jsonPath("$.revisions[0].editorUserAgent").doesNotExist());
        verify(comments).update(eq(12L), eq(42L), eq(new AdminCommentUpdateRequest(3, null, "APPROVED", null)),
                anyString(), eq("test"));
    }

    @Test
    void moderatorQueueExcludesSettingsAndProviderDiagnostics() throws Exception {
        signIn("moderator");
        var moderation = mock(AiModerationService.class);
        when(moderation.metrics()).thenReturn(new AiModerationService.ModerationMetrics(0, 0, 0, 0, 1, null));
        when(moderation.recentJobs(25)).thenReturn(List.of(new AiModerationJob().setId(1L).setContentType("COMMENT")
                .setContentRefId(42L).setContentVersion(1L).setStatus("FAILED")
                .setProviderModel("internal model").setLastError("private response")));

        mvc(new AdminAiModerationController(null, moderation, null, null, null))
                .perform(get("/api/admin/ai-moderation/queue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.failed").value(1))
                .andExpect(jsonPath("$.recentJobs[0].contentRefId").value(42))
                .andExpect(jsonPath("$.recentJobs[0].providerModel").doesNotExist())
                .andExpect(jsonPath("$.recentJobs[0].lastError").doesNotExist())
                .andExpect(jsonPath("$.settings").doesNotExist());
    }

    @Test
    void moderatorCanEditBusinessParametersButNotTaskSchedulesOrRestrictedModules() throws Exception {
        signIn("moderator");
        var modules = mock(AnalyseModuleConfigService.class);
        var scheduler = mock(AnalyseModuleScheduler.class);
        var module = new ModuleView("overdownload-analyse", true, List.of());
        when(modules.listModules()).thenReturn(List.of(module,
                new ModuleView("points-settings", true, List.of()),
                new ModuleView("geoip-city-blacklist", true, List.of()),
                new ModuleView("geoip-permissive", true, List.of())));
        when(modules.update("overdownload-analyse", Map.of("threshold-ratio", "3.5"), 12L)).thenReturn(module);
        var mvc = mvc(new AdminAnalyseModuleController(modules, scheduler, null, null, null));

        mvc.perform(get("/api/admin/modules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(module.id()));
        for (String id : List.of("points-settings", "geoip-city-blacklist", "geoip-permissive", module.id())) {
            mvc.perform(put("/api/admin/modules/{id}", id).contentType("application/json")
                            .content("{\"values\":{\"enabled\":\"false\"}}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(put("/api/admin/modules/{id}", module.id()).contentType("application/json")
                        .content("{\"values\":{\"schedule\":\"0 0 * * * *\"}}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/modules/points-settings").contentType("application/json")
                        .content("{\"values\":{\"login-enabled\":\"false\"}}"))
                .andExpect(status().isForbidden());
        verify(modules, never()).update(anyString(), anyMap(), anyLong());
        verifyNoInteractions(scheduler);

        mvc.perform(put("/api/admin/modules/{id}", module.id()).contentType("application/json")
                        .content("{\"values\":{\"threshold-ratio\":\"3.5\"}}"))
                .andExpect(status().isOk());
        verify(scheduler).refreshSchedules();
    }

    @Test
    void ordinaryUsersCannotReadRuleChoicesOrQuickBanEvenWithStaleAdminSession() throws Exception {
        signIn("user");
        var mvc = mvc(new AdminApiStub());
        for (String suffix : List.of("/coverage", "", "/42")) {
            mvc.perform(request(HttpMethod.POST, "/api/admin/ban-ranking/rules" + suffix))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void clientFeaturesRequireCurrentRoleAndRejectStaleUpdates() throws Exception {
        var mapper = mock(com.ghostchu.btn.sparkle.mapper.ClientFeatureMapper.class);
        var service = new com.ghostchu.btn.sparkle.service.ClientFeatureService(mapper, new com.fasterxml.jackson.databind.ObjectMapper());
        var mvc = mvc(new AdminClientFeatureController(service));
        String path = "/api/admin/client-features";
        String body = "{\"revision\":1,\"rules\":[]}";
        when(mapper.snapshot()).thenReturn(body);
        when(mapper.replace(1, "[]")).thenReturn(1, 0);
        signIn("user");
        mvc.perform(get(path)).andExpect(status().isForbidden());
        mvc.perform(put(path).contentType("application/json").content(body)).andExpect(status().isForbidden());
        signIn("moderator");
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
        mvc.perform(put(path).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        signIn("admin");
        mvc.perform(put(path).contentType("application/json").content(body)).andExpect(status().isConflict());
        mvc.perform(put(path).contentType("application/json").content("{}")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"admin, 200", "moderator, 200", "user, 403"})
    void cleanupUsesCurrentRole(String role, int expected) throws Exception {
        signIn(role);
        var service = mock(IClientDiscoveryService.class);
        when(service.deleteUnknown(12L)).thenReturn(3);
        var result = mvc(new AdminClientDiscoveryController(service))
                .perform(delete("/api/admin/client-discovery/unknown"))
                .andExpect(status().is(expected));
        if (expected == 200) {
            result.andExpect(jsonPath("$.deleted").value(3));
        } else {
            verifyNoInteractions(service);
        }
    }

    private MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .addInterceptors(new AdminAccessInterceptor(users))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private void signIn(String currentRole) {
        var principal = new SparkleUserDetails(new User().setId(12L).setRole("admin"), null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        when(users.getById(12L)).thenReturn(new User().setId(12L).setRole(currentRole));
    }

    @RestController
    @Profile("admin-moderator-access-stub")
    static class AdminApiStub {
        @RequestMapping("/api/admin/{*path}")
        String ok() {
            return "ok";
        }
    }
}
