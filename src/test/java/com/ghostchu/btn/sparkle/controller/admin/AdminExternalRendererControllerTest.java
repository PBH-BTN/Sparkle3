package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminExternalRendererModels.ExternalRendererNodeRequest;
import com.ghostchu.btn.sparkle.entity.ExternalRendererNodeEntity;
import com.ghostchu.btn.sparkle.mapper.ExternalRendererNodeMapper;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererDeliveryMode;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererLoadBalancer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminExternalRendererControllerTest {
    @Test
    void supportsDirectRedirectAndDoesNotEchoSecret() throws Exception {
        ExternalRendererNodeMapper mapper = mock(ExternalRendererNodeMapper.class);
        ExternalRendererLoadBalancer lb = mock(ExternalRendererLoadBalancer.class);
        ExternalRendererClient client = mock(ExternalRendererClient.class);

        when(lb.telemetry(any(Long.class), any(Integer.class)))
                .thenReturn(new ExternalRendererLoadBalancer.NodeTelemetry(1.0, 100, 0, 0, 0, false, 0));
        doAnswer(inv -> {
            ExternalRendererNodeEntity e = inv.getArgument(0);
            e.setId(7L);
            return 1;
        }).when(mapper).insert(any(ExternalRendererNodeEntity.class));

        AdminExternalRendererController controller = new AdminExternalRendererController(mapper, lb, client);
        var created = controller.create(new ExternalRendererNodeRequest(
                "edge-1",
                "http://10.0.0.5:8787/",
                "https://render.example.com/",
                ExternalRendererDeliveryMode.DIRECT_REDIRECT,
                "my-hmac-secret",
                120,
                6000,
                true
        ));

        assertEquals("http://10.0.0.5:8787", created.baseUrl());
        assertEquals("https://render.example.com", created.publicBaseUrl());
        assertEquals(ExternalRendererDeliveryMode.DIRECT_REDIRECT, created.deliveryMode());
        assertTrue(created.secretConfigured());
        verify(lb).invalidateNodes();
    }
}
