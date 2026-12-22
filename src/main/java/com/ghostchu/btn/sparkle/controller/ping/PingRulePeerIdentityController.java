package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnRuleset;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

@RestController
public class PingRulePeerIdentityController extends BasePingController {

    @Autowired
    private BtnRuntimeConfigService configService;

    @Autowired
    private IRuleService ruleService;

    @Autowired
    @Qualifier("stringStringRedisTemplate")
    private RedisTemplate<String, String> redisTemplate;
    @Autowired
    private PointAwardContext pointAwardContext;
    @Autowired(required = false)
    private RuleSnapshotCache ruleSnapshotCache;
    @Autowired(required = false)
    private ObjectMapper objectMapper;

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Read the peer identity ruleset",
            description = "Returns peer ID, client name, port, and script rules grouped by category. The current implementation always "
                    + "returns the ruleset and its revision, even when rev matches. BTN application authentication is optional. A "
                    + "resolved, active application may receive points for a rules fetch. When proof of work is enabled for this "
                    + "capability, obtain a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID and "
                    + "X-BTN-PowSolution headers.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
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
            description = "Peer identity rules and their current revision.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BtnRuleset.class),
                examples = @ExampleObject(value = """
                    {
                      "client_name": {},
                      "ip": {},
                      "peer_id": {},
                      "port": {
                        "example-category": [
                          51413
                        ]
                      },
                      "script": {},
                      "version": "12345678"
                    }
                    """)),
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "\"12345678\"")))
    @ApiResponse(
            responseCode = "403",
            description = "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/rulePeerIdentity")
    public ResponseEntity<@NotNull Object> rulePeerIdentity(
            @Parameter(
                name = "rev",
                in = ParameterIn.QUERY,
                description = "Required compatibility parameter. The current implementation returns the complete ruleset for every value.",
                required = true,
                schema = @Schema(type = "string"),
                example = "\"12345678\"")
            @RequestParam("rev") String version
    ) throws PowCaptchaFailureException {
        if (configService.booleanValue("rulePeerIdentity", "powCaptcha")
                && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        var userapp = authenticateForRules();
        if (userapp != null && !userapp.isSuspended() && pointAwardContext != null) {
            pointAwardContext.recordConfigured(
                    userapp.getOwner(),
                    PointCategory.RULES_FETCH,
                    1,
                    0
            );
        }
        var policy = RuleSubscriptionService.resolvePolicy(userapp);
        String profileHash = policy.cacheProfileHash();
        if (ruleSnapshotCache != null) {
            RuleSnapshotCache.Snapshot cached = ruleSnapshotCache.getSnapshot(
                    RedisKeyConstant.RULE_PEER_IDENTITY_VERSION,
                    RedisKeyConstant.RULE_PEER_IDENTITY_VALUE,
                    profileHash
            );
            if (cached != null) {
                return ResponseEntity.ok()
                        .header("X-BTN-ContentVersion", cached.version())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(cached.value());
            }
        }
        List<Rule> peerId = filterPeerRules("peer_id", ruleService.getRulesByType("peer_id"), policy);
        List<Rule> clientName = filterPeerRules("client_name", ruleService.getRulesByType("client_name"), policy);
        List<Rule> port = filterPeerRules("port", ruleService.getRulesByType("port"), policy);
        List<Rule> script = filterPeerRules("script", ruleService.getRulesByType("script"), policy);

        Map<String, List<String>> peerIdRules = new HashMap<>();
        Map<String, List<String>> clientNameRules = new HashMap<>();
        Map<String, List<Integer>> portRules = new HashMap<>();
        Map<String, String> scriptRules = new HashMap<>();

        peerId.forEach(rule -> peerIdRules.compute(rule.getCategory(), (k, v) -> {
            if (v == null) {
                v = new ArrayList<>();
            }
            v.add(rule.getContent());
            return v;
        }));
        clientName.forEach(rule -> clientNameRules.compute(rule.getCategory(), (k, v) -> {
            if (v == null) {
                v = new ArrayList<>();
            }
            v.add(rule.getContent());
            return v;
        }));
        port.forEach(rule -> portRules.compute(rule.getCategory(), (k, v) -> {
            if (v == null) {
                v = new ArrayList<>();
            }
            v.add(Integer.parseInt(rule.getContent()));
            return v;
        }));
        script.forEach(rule -> scriptRules.put(rule.getCategory(), rule.getContent()));
        BtnRuleset ruleset = new BtnRuleset();
        ruleset.setPeerIdRules(peerIdRules);
        ruleset.setClientNameRules(clientNameRules);
        ruleset.setPortRules(portRules);
        ruleset.setScriptRules(scriptRules);
        String ver = profileHash == null
                ? String.valueOf(Objects.hash(peerId, clientName, port, script))
                : String.valueOf(Objects.hash(profileHash, peerId, clientName, port, script));
        ruleset.setVersion(ver);
        if (ruleSnapshotCache != null && objectMapper != null) {
            try {
                String json = objectMapper.writeValueAsString(ruleset);
                ruleSnapshotCache.putSnapshot(
                        RedisKeyConstant.RULE_PEER_IDENTITY_VERSION,
                        RedisKeyConstant.RULE_PEER_IDENTITY_VALUE,
                        profileHash,
                        ver,
                        json
                );
                return ResponseEntity.ok()
                        .header("X-BTN-ContentVersion", ver)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json);
            } catch (Exception ignored) {
                // Fall back to returning the object directly
            }
        }
        return ResponseEntity.ok().header("X-BTN-ContentVersion", ver).body(ruleset);
    }

    private static List<Rule> filterPeerRules(
            String type,
            List<Rule> rules,
            RuleSubscriptionService.FilterPolicy policy
    ) {
        if (policy.allEnabled() || rules.isEmpty()) {
            return rules;
        }
        return rules.stream()
                .filter(rule -> policy.allows(RuleSubscriptionService.manualKey(type, rule.getCategory())))
                .toList();
    }

    @Component
    public static class RulePeerIdentityBtnModule extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("rulePeerIdentity", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("rulePeerIdentity", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("rulePeerIdentity", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("rulePeerIdentity", "powCaptcha");
        }

        @Override
        public String getConfigKey() {
            return "rule_peer_identity";
        }
    }
}
