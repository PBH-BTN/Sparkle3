package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.plugin.api.PluginHttpResponse;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingRequest;
import com.ghostchu.btn.sparkle.plugin.runtime.ManagedPlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
public class PingPluginController extends BasePingController {
    private static final int MAX_REQUEST_BODY_BYTES = 2 * 1024 * 1024;
    private static final List<String> SKIPPED_RESPONSE_HEADERS = List.of(
            "transfer-encoding", "connection", "keep-alive", "content-length", "content-type"
    );

    private final PluginManager pluginManager;

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Forward GET request to a plugin BTN ping endpoint",
            description = "Dispatches a GET request under /ping/plugins/{pluginId}/** to the enabled plugin's registered "
                    + "PluginPingHttpHandler. BTN application authentication is optional and passed to the plugin when resolved. "
                    + "Proof-of-work headers X-BTN-PowID and X-BTN-PowSolution are pre-validated when supplied.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession when proof of work is required by the plugin.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "Plugin-defined BTN response payload.",
            content = @Content(
                    mediaType = "application/octet-stream",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "204", description = "No content or revision unchanged.", content = @Content)
    @ApiResponse(responseCode = "304", description = "Not modified (ETag matched).", content = @Content)
    @ApiResponse(
            responseCode = "403",
            description = "Access denied or required proof-of-work verification failed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "Plugin is not enabled, has no ping handler, or the requested subpath was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/plugins/{pluginId}/**")
    public ResponseEntity<byte[]> proxyGet(
            @Parameter(description = "Unique plugin identifier", example = "peerml-scorer")
            @PathVariable String pluginId,
            HttpServletRequest httpRequest
    ) {
        return forward(pluginId, httpRequest);
    }

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Forward POST request to a plugin BTN ping endpoint",
            description = "Dispatches a POST request under /ping/plugins/{pluginId}/** to the enabled plugin's registered "
                    + "PluginPingHttpHandler. BTN application authentication is optional and passed to the plugin when resolved. "
                    + "Proof-of-work headers X-BTN-PowID and X-BTN-PowSolution are pre-validated when supplied.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession when proof of work is required by the plugin.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "Plugin-defined request payload.",
            content = @Content(
                    mediaType = "application/octet-stream",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(
            responseCode = "200",
            description = "Plugin-defined BTN response payload.",
            content = @Content(
                    mediaType = "application/octet-stream",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "204", description = "No content or revision unchanged.", content = @Content)
    @ApiResponse(responseCode = "304", description = "Not modified (ETag matched).", content = @Content)
    @ApiResponse(
            responseCode = "403",
            description = "Access denied or required proof-of-work verification failed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "Plugin is not enabled, has no ping handler, or the requested subpath was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @PostMapping("/ping/plugins/{pluginId}/**")
    public ResponseEntity<byte[]> proxyPost(
            @Parameter(description = "Unique plugin identifier", example = "peerml-scorer")
            @PathVariable String pluginId,
            HttpServletRequest httpRequest
    ) {
        return forward(pluginId, httpRequest);
    }

    private ResponseEntity<byte[]> forward(String pluginId, HttpServletRequest httpRequest) {
        ManagedPlugin managed = pluginManager.getPlugin(pluginId)
                .filter(p -> p.getState() == PluginState.ENABLED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin not found"));
        PluginPingHttpHandler handler = managed.getPingHttpHandler();
        if (handler == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin does not expose a BTN ping endpoint");
        }

        String subPath = extractRelativeSubpath(httpRequest, "/ping/plugins/" + pluginId);
        String normalizedPath = (subPath == null || subPath.isBlank())
                ? "/"
                : (subPath.startsWith("/") ? subPath : "/" + subPath);

        Userapp userapp = authenticateForRules();
        boolean powValidated = httpRequest.getHeader("X-BTN-PowID") != null
                && httpRequest.getHeader("X-BTN-PowSolution") != null
                && validatePowCaptcha();

        byte[] bodyBytes = "POST".equalsIgnoreCase(httpRequest.getMethod())
                ? readLimitedBody(httpRequest)
                : new byte[0];

        Map<String, List<String>> queryParams = new LinkedHashMap<>();
        if (httpRequest.getParameterMap() != null) {
            httpRequest.getParameterMap().forEach((k, v) -> queryParams.put(k, v == null ? List.of() : List.of(v)));
        }

        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> headerNames = httpRequest.getHeaderNames();
        if (headerNames != null) {
            while (headerNames.hasMoreElements()) {
                String name = headerNames.nextElement();
                headers.put(name.toLowerCase(Locale.ROOT), httpRequest.getHeader(name));
            }
        }

        PluginPingRequest pluginRequest = new PluginPingRequest(
                httpRequest.getMethod().toUpperCase(Locale.ROOT),
                normalizedPath,
                Collections.unmodifiableMap(queryParams),
                Collections.unmodifiableMap(headers),
                bodyBytes,
                httpRequest.getRemoteAddr(),
                userapp == null ? null : userapp.getId(),
                userapp == null ? null : userapp.getOwner(),
                userapp != null && userapp.isSuspended(),
                powValidated
        );

        PluginHttpResponse pluginResponse;
        ClassLoader prevCl = Thread.currentThread().getContextClassLoader();
        if (managed.getClassLoader() != null) {
            Thread.currentThread().setContextClassLoader(managed.getClassLoader());
        }
        try {
            pluginResponse = handler.handle(pluginRequest);
        } catch (ResponseStatusException rse) {
            throw rse;
        } catch (IllegalArgumentException iae) {
            pluginResponse = PluginHttpResponse.badRequest(iae.getMessage());
        } catch (Exception e) {
            log.error("Plugin '{}' BTN ping {} {} failed", pluginId, pluginRequest.method(), normalizedPath, e);
            pluginResponse = PluginHttpResponse.errorJson(500, "Plugin failed to handle request");
        } finally {
            Thread.currentThread().setContextClassLoader(prevCl);
        }

        if (pluginResponse == null) {
            return ResponseEntity.noContent().build();
        }
        byte[] responseBody = pluginResponse.body() == null ? new byte[0] : pluginResponse.body();
        HttpHeaders responseHeaders = new HttpHeaders();
        if ((responseBody.length > 0 || pluginResponse.status() == 200)
                && pluginResponse.contentType() != null
                && !pluginResponse.contentType().isBlank()) {
            responseHeaders.set(HttpHeaders.CONTENT_TYPE, pluginResponse.contentType());
        }
        if (pluginResponse.headers() != null) {
            pluginResponse.headers().forEach((k, v) -> {
                if (k != null && v != null && !SKIPPED_RESPONSE_HEADERS.contains(k.toLowerCase(Locale.ROOT))) {
                    responseHeaders.set(k, v);
                }
            });
        }
        return ResponseEntity.status(pluginResponse.status())
                .headers(responseHeaders)
                .body(responseBody.length == 0 && (pluginResponse.status() == 204 || pluginResponse.status() == 304)
                        ? null
                        : responseBody);
    }

    private static String extractRelativeSubpath(HttpServletRequest request, String prefix) {
        String uri = request.getRequestURI();
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx)) {
            uri = uri.substring(ctx.length());
        }
        int idx = uri.indexOf(prefix);
        if (idx < 0) {
            return "/";
        }
        String tail = uri.substring(idx + prefix.length());
        return tail.isEmpty() ? "/" : tail;
    }

    private byte[] readLimitedBody(HttpServletRequest request) {
        try {
            byte[] raw = request.getInputStream().readNBytes(MAX_REQUEST_BODY_BYTES + 1);
            if (raw.length > MAX_REQUEST_BODY_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Request payload too large");
            }
            return raw;
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read request body");
        }
    }
}
