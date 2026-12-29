package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.entity.SignatureRendererNodeEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureRendererNodeMapper;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RenderPayload;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RendererTarget;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignatureRendererLoadBalancerTest {
    @Test
    void degradesWeightWithFailureRateAndAppliesCooldown() {
        SignatureRendererNodeMapper mapper = mock(SignatureRendererNodeMapper.class);
        SignatureRenderClient client = mock(SignatureRenderClient.class);
        SignatureRendererLoadBalancer lb = new SignatureRendererLoadBalancer(mapper, client);

        RendererTarget healthy = new RendererTarget(1L, "n1", "http://n1", "s1", 100, 5000);
        RendererTarget flaky = new RendererTarget(2L, "n2", "http://n2", "s2", 100, 5000);

        long now = System.currentTimeMillis();
        for (int i = 0; i < 10; i++) lb.recordSuccess(1L, 50);
        for (int i = 0; i < 5; i++) lb.recordFailure(2L, now);

        var tHealthy = lb.telemetry(1L, 100);
        var tFlaky = lb.telemetry(2L, 100);
        assertEquals(1.0, tHealthy.successRate());
        assertTrue(tFlaky.successRate() < 0.6);
        assertTrue(tFlaky.effectiveWeight() < tHealthy.effectiveWeight());
        assertTrue(tFlaky.inCooldown());
        assertFalse(tHealthy.inCooldown());

        // While node 2 is in cooldown, node 1 is chosen.
        RendererTarget picked = lb.selectNext(List.of(healthy, flaky), Set.of(), now + 1_000L);
        assertEquals(1L, picked.id());
    }

    @Test
    void failsOverToHealthyNodeWhenFirstNodeFails() throws Exception {
        SignatureRendererNodeMapper mapper = mock(SignatureRendererNodeMapper.class);
        SignatureRenderClient client = mock(SignatureRenderClient.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                new SignatureRendererNodeEntity().setId(1L).setName("a").setBaseUrl("http://a").setSecretKey("sa").setBaseWeight(100).setTimeoutMs(5000).setEnabled(true),
                new SignatureRendererNodeEntity().setId(2L).setName("b").setBaseUrl("http://b").setSecretKey("sb").setBaseWeight(100).setTimeoutMs(5000).setEnabled(true)
        ));

        byte[] okPng = new byte[]{1, 2, 3, 4};
        when(client.render(argThat(t -> t != null && t.id() == 1L), any()))
                .thenThrow(new RendererClientException(503, "overloaded"));
        when(client.render(argThat(t -> t != null && t.id() == 2L), any()))
                .thenReturn(okPng);

        SignatureRendererLoadBalancer lb = new SignatureRendererLoadBalancer(mapper, client);
        byte[] result = lb.renderWithFailover(new RenderPayload("<div/>", "", "", 100, 50, 1.0, "png", Map.of()));
        assertArrayEquals(okPng, result);
        assertEquals(1L, Long.parseLong(Long.toString(lb.telemetry(1L, 100).failedRequests())));
        assertEquals(1L, Long.parseLong(Long.toString(lb.telemetry(2L, 100).totalRequests())));
    }
}
