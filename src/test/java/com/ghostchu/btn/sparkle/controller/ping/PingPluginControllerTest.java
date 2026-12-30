package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.plugin.api.PluginDescriptor;
import com.ghostchu.btn.sparkle.plugin.api.PluginHttpResponse;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingRequest;
import com.ghostchu.btn.sparkle.plugin.runtime.ManagedPlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import com.ghostchu.btn.sparkle.service.IPowCaptchaService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PingPluginControllerTest {

    @Test
    void routesToEnabledPluginPingHandlerWithAuthAndPowAndHeaders() {
        PluginManager pluginManager = mock(PluginManager.class);
        PluginDescriptor descriptor = new PluginDescriptor(
                "peerml-scorer", "PeerML", "1.0.0", "desc", "author",
                "com.example.Main", "3.0.0", null, List.of(), "index.html"
        );
        ManagedPlugin managed = new ManagedPlugin(descriptor, Path.of("plugin.jar"), OffsetDateTime.now());
        managed.setState(PluginState.ENABLED);

        AtomicReference<PluginPingRequest> captured = new AtomicReference<>();
        managed.setPingHttpHandler(req -> {
            captured.set(req);
            if ("unchanged".equals(req.queryParam("rev"))) {
                return PluginHttpResponse.noContent(Map.of("X-BTN-ContentVersion", "abc123"));
            }
            if ("\"abc123\"".equals(req.header("If-None-Match"))) {
                return PluginHttpResponse.notModified(Map.of("ETag", "\"abc123\""));
            }
            if ("deny".equals(req.queryParam("mode"))) {
                return PluginHttpResponse.errorJson(403, "PoW required");
            }
            return PluginHttpResponse.binary(200, "application/gzip",
                    Map.of("X-BTN-ContentVersion", "abc123", "ETag", "\"abc123\""),
                    new byte[]{0x1f, (byte) 0x8b, 0x08});
        });
        when(pluginManager.getPlugin("peerml-scorer")).thenReturn(Optional.of(managed));

        PingPluginController controller = new PingPluginController(pluginManager);
        IUserappService userappService = mock(IUserappService.class);
        IPowCaptchaService powService = mock(IPowCaptchaService.class);
        PointsService pointsService = mock(PointsService.class);
        Userapp app = new Userapp().setId(42L).setOwner(99L);
        when(userappService.loginViaCredential(any(), any(), any(), any(), any())).thenReturn(app);
        when(powService.validateSession("pow-id", "sol")).thenReturn(true);

        ReflectionTestUtils.setField(controller, "userappService", userappService);
        ReflectionTestUtils.setField(controller, "pingCaptchaService", powService);
        ReflectionTestUtils.setField(controller, "pointsService", pointsService);

        // 200 binary with auth & PoW
        MockHttpServletRequest req200 = new MockHttpServletRequest("GET", "/ping/plugins/peerml-scorer/model");
        req200.addHeader("X-BTN-AppID", "app-id");
        req200.addHeader("X-BTN-AppSecret", "app-secret");
        req200.addHeader("X-BTN-PowID", "pow-id");
        req200.addHeader("X-BTN-PowSolution", "sol");
        req200.setRemoteAddr("198.51.100.1");
        ReflectionTestUtils.setField(controller, "request", req200);

        var resp200 = controller.proxyGet("peerml-scorer", req200);
        assertThat(resp200.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp200.getHeaders().getFirst("Content-Type")).isEqualTo("application/gzip");
        assertThat(resp200.getHeaders().getFirst("X-BTN-ContentVersion")).isEqualTo("abc123");
        assertThat(resp200.getBody()).containsExactly(0x1f, (byte) 0x8b, 0x08);
        assertThat(captured.get().path()).isEqualTo("/model");
        assertThat(captured.get().userappId()).isEqualTo(42L);
        assertThat(captured.get().userappOwnerId()).isEqualTo(99L);
        assertThat(captured.get().powValidated()).isTrue();

        // 204 no content
        MockHttpServletRequest req204 = new MockHttpServletRequest("GET", "/ping/plugins/peerml-scorer/model");
        req204.setParameter("rev", "unchanged");
        req204.setRemoteAddr("198.51.100.1");
        ReflectionTestUtils.setField(controller, "request", req204);
        var resp204 = controller.proxyGet("peerml-scorer", req204);
        assertThat(resp204.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(resp204.getHeaders().getFirst("X-BTN-ContentVersion")).isEqualTo("abc123");
        assertThat(resp204.getBody()).isNull();

        // 304 not modified
        MockHttpServletRequest req304 = new MockHttpServletRequest("GET", "/ping/plugins/peerml-scorer/model");
        req304.addHeader("If-None-Match", "\"abc123\"");
        req304.setRemoteAddr("198.51.100.1");
        ReflectionTestUtils.setField(controller, "request", req304);
        var resp304 = controller.proxyGet("peerml-scorer", req304);
        assertThat(resp304.getStatusCode()).isEqualTo(HttpStatus.NOT_MODIFIED);
        assertThat(resp304.getHeaders().getFirst("ETag")).isEqualTo("\"abc123\"");
        assertThat(resp304.getBody()).isNull();

        // 403 PoW error
        MockHttpServletRequest req403 = new MockHttpServletRequest("GET", "/ping/plugins/peerml-scorer/model");
        req403.setParameter("mode", "deny");
        req403.setRemoteAddr("198.51.100.1");
        ReflectionTestUtils.setField(controller, "request", req403);
        var resp403 = controller.proxyGet("peerml-scorer", req403);
        assertThat(resp403.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 404 missing plugin
        when(pluginManager.getPlugin("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.proxyGet("missing", req200))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");

        // 404 disabled plugin
        managed.setState(PluginState.DISABLED);
        assertThatThrownBy(() -> controller.proxyGet("peerml-scorer", req200))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
    }
}
