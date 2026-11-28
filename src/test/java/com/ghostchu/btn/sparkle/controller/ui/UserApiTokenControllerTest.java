package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.ApiTokenSummary;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreateApiTokenRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreatedApiToken;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserApiTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserApiTokenControllerTest {
    private static final String PATH = "/api/ui/api-tokens";
    private final UserApiTokenService service = mock(UserApiTokenService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new UserApiTokenController(service))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @BeforeEach
    void authenticate() {
        var principal = new SparkleUserDetails(new User().setId(42L), null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsTheCredentialOnlyOnCreationWithNoStore() throws Exception {
        UUID id = UUID.randomUUID();
        String token = "sbt_" + "A".repeat(43);
        String prefix = token.substring(0, 12);
        var now = OffsetDateTime.parse("2026-05-01T12:00:00Z");
        when(service.create(42L, new CreateApiTokenRequest("Automation", null)))
                .thenReturn(new CreatedApiToken(id, "Automation", prefix, now, null, token));
        when(service.list(42L)).thenReturn(List.of(new ApiTokenSummary(id, "Automation", prefix, now, null)));

        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Automation\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.token").value(token));
        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].prefix").value(prefix))
                .andExpect(jsonPath("$[0].expiresAt").hasJsonPath())
                .andExpect(jsonPath("$[0].token").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].tokenHash").doesNotHaveJsonPath());

        mvc.perform(delete(PATH + "/{id}", id)).andExpect(status().isNoContent());
        verify(service).revoke(42L, id);
    }

    @Test
    void rejectsMalformedTokenIdentifiersAndAnonymousCalls() throws Exception {
        mvc.perform(delete(PATH + "/{id}", "1-1-1-1-1"))
                .andExpect(status().isBadRequest());
        SecurityContextHolder.clearContext();
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }
}
