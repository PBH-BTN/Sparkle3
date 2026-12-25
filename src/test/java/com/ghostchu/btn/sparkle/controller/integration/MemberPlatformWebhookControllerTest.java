package com.ghostchu.btn.sparkle.controller.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.MemberPlatform;
import com.ghostchu.btn.sparkle.controller.handler.GlobalExceptionHandler;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AfdianIntegrationService;
import com.ghostchu.btn.sparkle.service.MemberPlatformService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberPlatformWebhookControllerTest {
    private MemberPlatformService memberPlatformService;
    private AfdianIntegrationService afdianService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        memberPlatformService = mock(MemberPlatformService.class);
        afdianService = mock(AfdianIntegrationService.class);
        var controller = new MemberPlatformWebhookController(
                memberPlatformService,
                afdianService,
                new ObjectMapper()
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void acceptsAfdianWebhookWithMatchingSecret() throws Exception {
        when(afdianService.ingestWebhook(eq("xxxyyyzzz"), any())).thenReturn(1);

        mockMvc.perform(post("/api/integrations/memberships/afdian")
                        .queryParam("secret", "xxxyyyzzz")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ec":200,"em":"ok","data":{"type":"order","order":{"out_trade_no":"ORD-1","user_id":"U-1"}}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ec").value(200))
                .andExpect(jsonPath("$.em").value(""));

        verify(afdianService).ingestWebhook(eq("xxxyyyzzz"), any());
    }

    @Test
    void acceptsUppercaseAfdianPathWithMatchingSecret() throws Exception {
        when(memberPlatformService.parseProvider("AFDIAN")).thenReturn(MemberPlatform.AFDIAN);
        when(afdianService.ingestWebhook(eq("xxxyyyzzz"), any())).thenReturn(1);

        mockMvc.perform(post("/api/integrations/memberships/AFDIAN")
                        .queryParam("secret", "xxxyyyzzz")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ec":200,"em":"ok","data":{"type":"order","order":{"out_trade_no":"ORD-1","user_id":"U-1"}}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ec").value(200))
                .andExpect(jsonPath("$.em").value(""));
    }

    @Test
    void rejectsAfdianWebhookWhenSecretDoesNotMatch() throws Exception {
        when(afdianService.ingestWebhook(eq("wrong"), any()))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "Afdian webhook secret is invalid"));

        mockMvc.perform(post("/api/integrations/memberships/afdian")
                        .queryParam("secret", "wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ec":200,"em":"ok","data":{"type":"order","order":{"out_trade_no":"ORD-1","user_id":"U-1"}}}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void rejectsAfdianWebhookWithInvalidJson() throws Exception {
        mockMvc.perform(post("/api/integrations/memberships/afdian")
                        .queryParam("secret", "xxxyyyzzz")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }
}
