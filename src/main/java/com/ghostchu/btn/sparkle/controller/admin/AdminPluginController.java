package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.PluginAdminModels.PluginListResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.PluginAdminModels.PluginMenuItemView;
import com.ghostchu.btn.sparkle.controller.admin.dto.PluginAdminModels.PluginSummaryView;
import com.ghostchu.btn.sparkle.plugin.api.PluginAdminHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginHttpRequest;
import com.ghostchu.btn.sparkle.plugin.api.PluginHttpResponse;
import com.ghostchu.btn.sparkle.plugin.runtime.ManagedPlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.SETTINGS;

@RestController
@RequestMapping("/api/admin/plugins")
@RequiredArgsConstructor
@Slf4j
public class AdminPluginController {
    private static final int MAX_REQUEST_BODY_BYTES = 2 * 1024 * 1024;
    private static final List<String> SKIPPED_RESPONSE_HEADERS = List.of(
            "transfer-encoding", "connection", "keep-alive", "content-length", "content-type"
    );

    private final PluginManager pluginManager;

    @GetMapping
    @Operation(
            summary = "List installed Sparkle3 plugins",
            description = "Returns the plugin loader status, configured plugin directory, and metadata including admin sub-menu items for all discovered plugin JARs."
    )
    public PluginListResponse listPlugins() {
        List<PluginSummaryView> views = pluginManager.listPlugins().stream()
                .map(this::toSummary)
                .toList();
        return new PluginListResponse(
                pluginManager.isEnabled(),
                pluginManager.getPluginsDirectory().toString(),
                views
        );
    }

    @GetMapping("/{pluginId}")
    @Operation(
            summary = "Get plugin metadata",
            description = "Returns lifecycle status, version metadata, and registered admin sub-menu items for a single plugin ID."
    )
    public PluginSummaryView getPlugin(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId
    ) {
        ManagedPlugin plugin = pluginManager.getPlugin(pluginId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin not found"));
        return toSummary(plugin);
    }

    @GetMapping("/{pluginId}/assets/**")
    @Operation(
            summary = "Serve embedded plugin admin UI asset",
            description = "Streams a static HTML, JavaScript, CSS, or image asset packaged inside the enabled plugin JAR under plugin-ui/."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Embedded plugin asset bytes.",
            content = @Content(
                    mediaType = "application/octet-stream",
                    schema = @Schema(type = "string", format = "binary"),
                    examples = @ExampleObject(name = "htmlAsset", value = "<!doctype html><html><body>Plugin UI</body></html>")
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Plugin is not enabled or the requested asset does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError"))
    )
    public ResponseEntity<byte[]> serveAsset(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request
    ) {
        String assetPath = extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/assets");
        var asset = pluginManager.readPluginAsset(pluginId, assetPath)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin asset not found"));
        boolean isHtml = asset.contentType().startsWith("text/html");
        CacheControl cacheControl = isHtml
                ? CacheControl.noCache()
                : CacheControl.maxAge(Duration.ofHours(1)).cachePrivate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, asset.contentType())
                .cacheControl(cacheControl)
                .body(asset.bytes());
    }

    @GetMapping("/{pluginId}/api/**")
    @Operation(
            summary = "Forward GET request to plugin admin API",
            description = "Forwards an authenticated administrator GET request to the enabled plugin's registered PluginAdminHttpHandler."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Plugin-defined response payload.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginGetResponse", value = "{\"enabled\":true}")
            )
    )
    public ResponseEntity<byte[]> proxyGet(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return forwardToPlugin(pluginId, extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/api"), request, principal);
    }

    @PostMapping("/{pluginId}/api/**")
    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, target = SETTINGS, targetVariable = "pluginId")
    @Operation(
            summary = "Forward POST request to plugin admin API",
            description = "Forwards an authenticated administrator POST request and JSON payload to the enabled plugin's registered PluginAdminHttpHandler."
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "Plugin-defined request payload.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPostRequest", value = "{\"action\":\"run\"}")
            )
    )
    @ApiResponse(
            responseCode = "200",
            description = "Plugin-defined response payload.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPostResponse", value = "{\"accepted\":true}")
            )
    )
    public ResponseEntity<byte[]> proxyPost(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return forwardToPlugin(pluginId, extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/api"), request, principal);
    }

    @PutMapping("/{pluginId}/api/**")
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = SETTINGS, targetVariable = "pluginId")
    @Operation(
            summary = "Forward PUT request to plugin admin API",
            description = "Forwards an authenticated administrator PUT request to update plugin configuration or state."
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "Plugin-defined update payload.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPutRequest", value = "{\"enabled\":true}")
            )
    )
    @ApiResponse(
            responseCode = "200",
            description = "Updated plugin resource.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPutResponse", value = "{\"enabled\":true}")
            )
    )
    public ResponseEntity<byte[]> proxyPut(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return forwardToPlugin(pluginId, extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/api"), request, principal);
    }

    @PatchMapping("/{pluginId}/api/**")
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = SETTINGS, targetVariable = "pluginId")
    @Operation(
            summary = "Forward PATCH request to plugin admin API",
            description = "Forwards an authenticated administrator PATCH request for partial plugin updates."
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "Plugin-defined partial update payload.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPatchRequest", value = "{\"enabled\":false}")
            )
    )
    @ApiResponse(
            responseCode = "200",
            description = "Updated plugin resource.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginPatchResponse", value = "{\"enabled\":false}")
            )
    )
    public ResponseEntity<byte[]> proxyPatch(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return forwardToPlugin(pluginId, extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/api"), request, principal);
    }

    @DeleteMapping("/{pluginId}/api/**")
    @AuditWrite(module = INTEGRATIONS, operation = DELETE, target = SETTINGS, targetVariable = "pluginId")
    @Operation(
            summary = "Forward DELETE request to plugin admin API",
            description = "Forwards an authenticated administrator DELETE request to remove a plugin-managed resource."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Plugin deletion response.",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(type = "object"),
                    examples = @ExampleObject(name = "pluginDeleteResponse", value = "{\"deleted\":true}")
            )
    )
    public ResponseEntity<byte[]> proxyDelete(
            @Parameter(description = "Unique plugin identifier", example = "qbt-badpeers-detector")
            @PathVariable String pluginId,
            HttpServletRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return forwardToPlugin(pluginId, extractRelativeSubpath(request, "/api/admin/plugins/" + pluginId + "/api"), request, principal);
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

    private ResponseEntity<byte[]> forwardToPlugin(
            String pluginId,
            String apiPath,
            HttpServletRequest request,
            SparkleUserDetails principal
    ) {
        ManagedPlugin managed = pluginManager.getPlugin(pluginId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin not found"));
        if (managed.getState() != PluginState.ENABLED) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Plugin is not enabled");
        }
        PluginAdminHttpHandler handler = managed.getHttpHandler();
        if (handler == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Plugin does not expose an admin API");
        }

        byte[] bodyBytes = readLimitedBody(request);
        Map<String, List<String>> queryParams = new LinkedHashMap<>();
        request.getParameterMap().forEach((k, v) -> queryParams.put(k, v == null ? List.of() : List.of(v)));

        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames != null) {
            while (headerNames.hasMoreElements()) {
                String name = headerNames.nextElement();
                String lower = name.toLowerCase(Locale.ROOT);
                if (!"cookie".equals(lower) && !"authorization".equals(lower)) {
                    headers.put(lower, request.getHeader(name));
                }
            }
        }

        String normalizedPath = (apiPath == null || apiPath.isBlank()) ? "/" : (apiPath.startsWith("/") ? apiPath : "/" + apiPath);
        boolean isAdmin = Boolean.TRUE.equals(request.getAttribute(AdminAccessInterceptor.ADMINISTRATOR));
        PluginHttpRequest pluginRequest = new PluginHttpRequest(
                request.getMethod().toUpperCase(Locale.ROOT),
                normalizedPath,
                Collections.unmodifiableMap(queryParams),
                Collections.unmodifiableMap(headers),
                bodyBytes,
                principal == null ? null : principal.getUserId(),
                principal == null ? null : principal.getUsername(),
                isAdmin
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
            log.error("Plugin '{}' admin API {} {} failed", pluginId, pluginRequest.method(), normalizedPath, e);
            pluginResponse = PluginHttpResponse.errorJson(500, "Plugin failed to handle request");
        } finally {
            Thread.currentThread().setContextClassLoader(prevCl);
        }

        if (pluginResponse == null) {
            return ResponseEntity.noContent().build();
        }
        HttpHeaders responseHeaders = new HttpHeaders();
        String contentType = (pluginResponse.contentType() == null || pluginResponse.contentType().isBlank())
                ? MediaType.APPLICATION_JSON_VALUE
                : pluginResponse.contentType();
        responseHeaders.set(HttpHeaders.CONTENT_TYPE, contentType);
        if (pluginResponse.headers() != null) {
            pluginResponse.headers().forEach((k, v) -> {
                if (k != null && v != null && !SKIPPED_RESPONSE_HEADERS.contains(k.toLowerCase(Locale.ROOT))) {
                    responseHeaders.set(k, v);
                }
            });
        }
        byte[] responseBody = pluginResponse.body() == null ? new byte[0] : pluginResponse.body();
        return ResponseEntity.status(pluginResponse.status())
                .headers(responseHeaders)
                .body(responseBody);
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

    private PluginSummaryView toSummary(ManagedPlugin plugin) {
        var d = plugin.getDescriptor();
        List<PluginMenuItemView> menus = plugin.getMenuItems().stream()
                .map(m -> new PluginMenuItemView(m.id(), m.labelZh(), m.labelEn(), m.icon(), m.order()))
                .toList();
        return new PluginSummaryView(
                d.id(),
                d.name(),
                d.version(),
                d.description(),
                d.author(),
                plugin.getState().name(),
                plugin.getErrorMessage(),
                plugin.getLoadedAt(),
                plugin.isHasUi(),
                plugin.getHttpHandler() != null,
                menus
        );
    }
}
