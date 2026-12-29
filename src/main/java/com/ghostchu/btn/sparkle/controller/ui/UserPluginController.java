package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.plugin.api.UserPagePlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ui/plugins")
public class UserPluginController {
    private final PluginManager plugins;
    private final IUserService users;

    private UserPagePlugin page(String id) {
        return plugins.getPlugin(id).filter(p -> p.getState() == PluginState.ENABLED)
                .map(p -> p.getInstance()).filter(UserPagePlugin.class::isInstance)
                .map(UserPagePlugin.class::cast)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping
    @Operation(summary = "List enabled signed-in plugin pages", description = "Returns localized navbar labels only for active plugins that expose a user page.")
    public java.util.List<Map<String,String>> pages() {
        return plugins.listPlugins().stream().filter(p -> p.getState() == PluginState.ENABLED
                && p.getInstance() instanceof UserPagePlugin).map(p -> {
                    var item = page(p.getDescriptor().id()).navigation();
                    return Map.of("id", p.getDescriptor().id(), "zh", item.labelZh(), "en", item.labelEn(),
                            "moderatorPage", page(p.getDescriptor().id()).moderatorPage());
                }).toList();
    }

    @GetMapping("/i18n")
    @Operation(summary = "Load merged i18n messages from enabled plugins",
            description = "Returns locale message trees declared in META-INF/sparkle-plugin.json of enabled plugins.")
    public Map<String, Map<String, Object>> i18n() {
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (var plugin : plugins.listPlugins()) {
            if (plugin.getState() != PluginState.ENABLED) {
                continue;
            }
            var pluginI18n = plugin.getDescriptor().i18n();
            if (pluginI18n == null || pluginI18n.isEmpty()) {
                continue;
            }
            for (var entry : pluginI18n.entrySet()) {
                String locale = entry.getKey();
                if (!"zh-CN".equals(locale) && !"en-US".equals(locale)) {
                    continue;
                }
                if (entry.getValue() != null) {
                    deepMergeStrings(merged.computeIfAbsent(locale, ignored -> new LinkedHashMap<>()), entry.getValue(), 0);
                }
            }
        }
        return merged;
    }

    @SuppressWarnings("unchecked")
    private static void deepMergeStrings(Map<String, Object> target, Map<?, ?> source, int depth) {
        if (depth > 8) {
            return;
        }
        for (var entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String key) || key.isBlank()) {
                continue;
            }
            Object val = entry.getValue();
            if (val instanceof String s) {
                target.put(key, s);
            } else if (val instanceof Map<?, ?> nested) {
                Object existing = target.get(key);
                Map<String, Object> child = existing instanceof Map<?, ?> m
                        ? (Map<String, Object>) m
                        : new LinkedHashMap<>();
                target.put(key, child);
                deepMergeStrings(child, nested, depth + 1);
            }
        }
    }

    @GetMapping("/{id}/assets/**")
    @Operation(summary = "Load an authenticated plugin page asset", description = "Serves a packaged file below the enabled plugin UI root. Returns 404 for unavailable pages.")
    public ResponseEntity<byte[]> asset(@PathVariable String id, jakarta.servlet.http.HttpServletRequest request) {
        String path = request.getRequestURI().split("/assets/", 2)[1];
        page(id);
        var asset = plugins.readPluginAsset(id, path)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(asset.contentType())).body(asset.bytes());
    }

    @PostMapping("/{id}/actions/{action}")
    // Plugins own their transactional domain audit. This dispatcher also handles read-only polling.
    @AuditWrite(module = OperationAuditModels.Module.INTEGRATIONS, operation = OperationAuditModels.Operation.IGNORE)
    @Operation(summary = "Execute a signed-in plugin action with plugin-defined JSON input and output",
            description = "Resolves the current user and roles for each call. Plugins authorize their actions and audit mutations.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/json", examples = @ExampleObject(value = "{\"month\":\"2026-12\"}"))))
    public Object action(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String id,
                         @PathVariable String action, @RequestBody Map<String,Object> body) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var user = users.getById(principal.getUserId());
        if (user == null || user.isSuspended()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        boolean admin = AdminPolicy.isAdmin(user);
        try {
            return page(id).execute(new UserPagePlugin.Viewer(user.getId(), admin || AdminPolicy.isModerator(user), admin), action, body);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
