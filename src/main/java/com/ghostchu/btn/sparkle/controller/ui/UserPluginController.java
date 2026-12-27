package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.plugin.api.UserPagePlugin;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginManager;
import com.ghostchu.btn.sparkle.plugin.runtime.PluginState;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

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
    @Operation(summary = "List enabled signed-in plugin pages")
    public java.util.List<Map<String,String>> pages() {
        return plugins.listPlugins().stream().filter(p -> p.getState() == PluginState.ENABLED
                && p.getInstance() instanceof UserPagePlugin).map(p -> {
                    var item = page(p.getDescriptor().id()).navigation();
                    return Map.of("id", p.getDescriptor().id(), "zh", item.labelZh(), "en", item.labelEn());
                }).toList();
    }

    @GetMapping("/{id}/assets/{*path}")
    @Operation(summary = "Load an authenticated plugin page asset")
    public ResponseEntity<byte[]> asset(@PathVariable String id, @PathVariable String path) {
        page(id);
        var asset = plugins.readPluginAsset(id, path.substring(1))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(asset.contentType())).body(asset.bytes());
    }

    @PostMapping("/{id}/actions/{action}")
    @Operation(summary = "Execute a signed-in plugin action with plugin-defined JSON input and output")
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
