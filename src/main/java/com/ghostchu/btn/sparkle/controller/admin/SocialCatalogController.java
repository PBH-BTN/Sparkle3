package com.ghostchu.btn.sparkle.controller.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.SocialCatalog;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/admin/social-login/configs")
@RequiredArgsConstructor
public class SocialCatalogController {
    private final SocialCatalog catalog;
    private final com.ghostchu.btn.sparkle.service.SocialLoginTasks tasks;

    @GetMapping("/health")
    @Operation(summary = "Last endpoint reachability check, excluding credentials",
            description = "Reports the most recent probe for each checked instance. This does not validate user credentials.")
    public java.util.Map<String,Boolean> health() { return tasks.health(); }
    private final com.ghostchu.btn.sparkle.service.SocialProtocols protocols;

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.IGNORE, target = Target.SETTINGS)
    @PostMapping("/discover")
    @Operation(summary = "Read and validate OpenID Connect discovery metadata",
            description = "The issuer and each returned endpoint must use a trusted origin.")
    public java.util.Map<String,String> discover(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "request", value = """
                                    {"issuer": "https://forum.example.org"}
                                    """)))
            @RequestBody java.util.Map<String,String> input) {
        return protocols.discover(input.get("issuer"));
    }

    public record Test(long uid, String key, int version, long deadline) implements java.io.Serializable {}

    public record CallbackBase(
            @Schema(description = "Fixed public HTTPS origin or empty if unset") String origin) {}

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PutMapping("/callback-base")
    @Operation(summary = "Set the public HTTPS callback origin",
            description = "Applies to all managed sign-in instances immediately. Paths and credentials are rejected.")
    public CallbackBase saveCallbackBase(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "origin",
                                    value = "{\"origin\":\"https://btn.example.org\"}")))
            @RequestBody CallbackBase input) {
        return new CallbackBase(catalog.saveOrigin(input.origin()));
    }

    @GetMapping("/callback-base")
    @Operation(summary = "Read the configured public callback origin",
            description = "An empty value means managed callback URLs are unavailable.")
    public CallbackBase callbackBase() {
        try { return new CallbackBase(catalog.origin()); }
        catch (ResponseStatusException missing) { return new CallbackBase(""); }
    }

    @GetMapping
    @Operation(summary = "List managed sign-in versions without credentials",
            description = "Results include prior revisions for rollback. Secrets are omitted.")
    public List<SocialCatalog.Version> list() { return catalog.versions(null); }

    @GetMapping("/{key}/impact")
    @Operation(summary = "Count identities and users without another active sign-in method",
            description = "Estimates the impact of disabling this instance using current bindings.")
    public SocialCatalog.Impact impact(@PathVariable String key) { return catalog.impact(key); }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PostMapping
    @Operation(summary = "Create an inactive sign-in configuration draft",
            description = "Returns the new revision number. Existing identity sources cannot be reassigned.")
    public int save(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "request", value = """
                                    {"key": "community", "name": "Community", "type": "GITHUB", "callback": "/auth/callback/community", "settings": {"client": "example", "authorization": "https://github.com/login/oauth/authorize", "token": "https://github.com/login/oauth/access_token", "userinfo": "https://api.github.com/user", "subject": "id"}}
                                    """)))
            @RequestBody SocialCatalog.Draft draft) { return catalog.save(draft); }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.EXECUTE, target = Target.SETTINGS)
    @PostMapping("/{key}/{version}/verify")
    @Operation(summary = "Start a browser test without signing into another account",
            description = "Continue at /login/social/{key} in the same session to test the specified revision.")
    public void verify(@AuthenticationPrincipal SparkleUserDetails principal, HttpSession session,
                       @PathVariable String key, @PathVariable int version) {
        long now = Instant.now().getEpochSecond();
        if (version <= 0 || principal == null || session.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                || session.getAttribute(SocialBindingController.INTENT) != null
                || session.getAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE) != null
                || !(session.getAttribute(SocialBindingController.RECENT) instanceof SocialBindingController.Intent recent)
                || recent.userId() != principal.getUserId() || recent.expiry() < now) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        catalog.version(key,version);
        session.setAttribute(Test.class.getName(),new Test(principal.getUserId(),key,version,now+300));
    }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PutMapping("/{key}/{version}/publish")
    @Operation(summary = "Publish or restore a verified version on a disabled instance",
            description = "Publishing selects the revision without enabling sign-in.")
    public void publish(@PathVariable String key, @PathVariable int version) { catalog.publish(key, version); }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @DeleteMapping("/{key}")
    @Operation(summary = "Archive an unused disabled instance",
            description = "The instance key remains reserved after archival.")
    public void archive(@PathVariable String key) { catalog.archive(key); }
}
