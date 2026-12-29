package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminRendererNodeRequest;
import com.ghostchu.btn.sparkle.entity.SignatureRendererNodeEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureRendererNodeMapper;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.service.signature.SignatureBuiltInTemplates;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureRendererLoadBalancer;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminSignatureControllerTest {
    @Test
    void doesNotEchoRendererSecretAndInvalidatesLoadBalancerOnCreate() throws Exception {
        SignatureSettingsService settings = mock(SignatureSettingsService.class);
        SignatureRenderService renderService = mock(SignatureRenderService.class);
        SignatureRendererNodeMapper nodeMapper = mock(SignatureRendererNodeMapper.class);
        SignatureRendererLoadBalancer lb = mock(SignatureRendererLoadBalancer.class);
        SignatureRenderClient client = mock(SignatureRenderClient.class);
        SignatureTemplateMapper tplMapper = mock(SignatureTemplateMapper.class);
        UserSignatureCardMapper cardMapper = mock(UserSignatureCardMapper.class);
        SignatureSlotValidator validator = mock(SignatureSlotValidator.class);
        SignatureBuiltInTemplates builtIn = mock(SignatureBuiltInTemplates.class);

        when(lb.telemetry(any(Long.class), any(Integer.class)))
                .thenReturn(new SignatureRendererLoadBalancer.NodeTelemetry(1.0, 100, 0, 0, 0, false, 0));
        doAnswer(inv -> {
            SignatureRendererNodeEntity e = inv.getArgument(0);
            e.setId(9L);
            return 1;
        }).when(nodeMapper).insert(any(SignatureRendererNodeEntity.class));
        when(nodeMapper.selectList(any())).thenReturn(List.of(
                new SignatureRendererNodeEntity().setId(9L).setName("eu-1")
                        .setBaseUrl("https://render.example.com").setSecretKey("super-secret")
                        .setBaseWeight(100).setTimeoutMs(8000).setEnabled(true)
        ));

        AdminSignatureController controller = new AdminSignatureController(
                settings, renderService, nodeMapper, lb, client, tplMapper, cardMapper, validator, builtIn);

        var created = controller.createRenderer(new AdminRendererNodeRequest(
                "eu-1", "https://render.example.com/", "super-secret", 100, 8000, true));
        assertEquals("https://render.example.com", created.baseUrl());
        assertTrue(created.secretConfigured());
        verify(lb).invalidateNodes();
        var list = controller.listRenderers();
        assertEquals(1, list.size());
        assertTrue(list.getFirst().secretConfigured());
    }
}
