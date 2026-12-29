package com.ghostchu.btn.sparkle.service.renderer;

import com.ghostchu.btn.sparkle.entity.ExternalRendererNodeEntity;
import com.ghostchu.btn.sparkle.mapper.ExternalRendererNodeMapper;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExternalRendererLoadBalancerTest {
    @Test
    void supportsDirectRedirectAndFailsOverToProxyNode() throws Exception {
        ExternalRendererNodeMapper mapper = mock(ExternalRendererNodeMapper.class);
        ExternalRendererClient client = mock(ExternalRendererClient.class);

        when(mapper.selectList(any())).thenReturn(List.of(
                new ExternalRendererNodeEntity().setId(1L).setName("direct-1")
                        .setBaseUrl("http://d1").setPublicBaseUrl("https://cdn.d1")
                        .setDeliveryMode("DIRECT_REDIRECT").setSecretKey("s1")
                        .setBaseWeight(100).setTimeoutMs(5000).setEnabled(true),
                new ExternalRendererNodeEntity().setId(2L).setName("proxy-2")
                        .setBaseUrl("http://p2").setPublicBaseUrl("")
                        .setDeliveryMode("PROXY").setSecretKey("s2")
                        .setBaseWeight(100).setTimeoutMs(5000).setEnabled(true)
        ));

        when(client.renderAndStore(argThat(t -> t != null && t.id() == 1L), any()))
                .thenThrow(new RendererClientException(503, "overloaded"));
        when(client.renderProxy(argThat(t -> t != null && t.id() == 2L), any()))
                .thenReturn(new ExternalRenderResult(
                        ExternalRendererDeliveryMode.PROXY,
                        new byte[]{1, 2, 3},
                        null,
                        "image/webp",
                        "\"etag2\"",
                        0L,
                        2L
                ));

        ExternalRendererLoadBalancer lb = new ExternalRendererLoadBalancer(mapper, client);
        var result = lb.renderWithFailover(new ExternalRenderRequest(
                "<div/>", "", "", 300, 100, 1.0, "webp", "sig:c:1", 3600, Map.of(), true));

        assertEquals(ExternalRendererDeliveryMode.PROXY, result.deliveryMode());
        assertEquals(2L, result.nodeId());
        assertEquals(1L, lb.telemetry(1L, 100).failedRequests());
        assertTrue(lb.telemetry(2L, 100).successRate() > 0.9);
    }
}
