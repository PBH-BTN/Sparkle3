package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.util.HexUtil;
import com.google.common.hash.Hashing;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Function;

@RestController
public class PingRuleIpController extends BasePingController {

    @Autowired(required = false)
    private List<IPDenyListRuleProvider> ipDenyListRuleProviders;

    @Autowired(required = false)
    private List<IPAllowListRuleProvider> ipAllowListRuleProviders;

    @Autowired(required = false)
    private List<IPPermissiveListRuleProvider> ipPermissiveListRuleProviders;

    @Autowired(required = false)
    private RuleProviderRegistry ruleProviderRegistry;

    @Autowired
    private BtnRuntimeConfigService configService;

    @Autowired
    private PointAwardContext pointAwardContext;

    @Autowired(required = false)
    private RuleSnapshotCache ruleSnapshotCache;

    @Autowired(required = false)
    private IRuleService ruleService;

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Download the current IP denylist",
            description = "Returns the current BTN IP denylist as plain text. Providers may include comments. Send the last revision in rev. "
                    + "A matching revision returns 204 and the current version header. BTN application authentication is optional. A "
                    + "resolved, active application may receive points for the fetch. When proof of work is enabled for this capability, "
                    + "obtain a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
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
            description = "The current denylist text.",
            content = @Content(
                mediaType = "text/plain",
                schema = @Schema(type = "string"),
                examples = @ExampleObject(value = "# Example denylist\n192.0.2.0/24\n2001:db8::/32\n")),
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "204",
            description = "The supplied revision equals the current revision. No body is returned.",
            content = @Content,
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "403",
            description = "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/ruleIpDenylist")
    public ResponseEntity<@NotNull Object> ipDenyList(
            @Parameter(
                name = "rev",
                in = ParameterIn.QUERY,
                description = "Previously received X-BTN-ContentVersion value. Use an empty value for a first fetch.",
                required = true,
                schema = @Schema(type = "string"),
                example = "\"\"")
            @RequestParam("rev") String version
    ) throws NoSuchAlgorithmException, PowCaptchaFailureException {
        if (configService.booleanValue("ruleIpDenylist", "powCaptcha")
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
        ResponseEntity<@NotNull String> response = serveIpList(
                "ip_denylist",
                version,
                policy,
                RedisKeyConstant.RULE_IP_DENYLIST_VERSION,
                RedisKeyConstant.RULE_IP_DENYLIST_VALUE,
                effectiveDenyProviders(),
                IPDenyListRuleProvider::getVersion,
                IPDenyListRuleProvider::getContent
        );
        return ResponseEntity.status(response.getStatusCode())
                .headers(response.getHeaders())
                .body(response.getBody());
    }

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Download the current IP allowlist",
            description = "Returns the current BTN IP allowlist as plain text. Providers may include comments. Send the last revision in "
                    + "rev. A matching revision returns 204 and the current version header. BTN application authentication is optional. "
                    + "A resolved, active application may receive points for the fetch. When proof of work is enabled for this "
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
            description = "The current allowlist text.",
            content = @Content(
                mediaType = "text/plain",
                schema = @Schema(type = "string"),
                examples = @ExampleObject(value = "# Example allowlist\n192.0.2.0/24\n2001:db8::/32\n")),
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "204",
            description = "The supplied revision equals the current revision. No body is returned.",
            content = @Content,
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "403",
            description = "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/ruleIpAllowlist")
    public ResponseEntity<@NotNull String> ipAllowList(
            @Parameter(
                name = "rev",
                in = ParameterIn.QUERY,
                description = "Previously received X-BTN-ContentVersion value. Use an empty value for a first fetch.",
                required = true,
                schema = @Schema(type = "string"),
                example = "\"\"")
            @RequestParam("rev") String version
    ) throws NoSuchAlgorithmException, PowCaptchaFailureException {
        if (configService.booleanValue("ruleIpAllowlist", "powCaptcha")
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
        return serveIpList(
                "ip_allowlist",
                version,
                policy,
                RedisKeyConstant.RULE_IP_ALLOWLIST_VERSION,
                RedisKeyConstant.RULE_IP_ALLOWLIST_VALUE,
                effectiveAllowProviders(),
                IPAllowListRuleProvider::getVersion,
                IPAllowListRuleProvider::getContent
        );
    }

    @BtnApplicationSecurity
    @SecurityRequirement
    @Operation(
            summary = "Download the current IP permissive list",
            description = "Returns the current BTN IP permissive list as plain text. Providers may include comments. Send the last "
                    + "revision in rev. A matching revision returns 204 and the current version header. When the IP permissive list "
                    + "capability is disabled, returns an empty list with an empty-content version header so clients clear cached entries. "
                    + "BTN application authentication is optional. A resolved, active application may receive points for the fetch. "
                    + "When proof of work is enabled for this capability, obtain a new challenge and send its ID and Base64-encoded "
                    + "nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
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
            description = "The current permissive list text.",
            content = @Content(
                mediaType = "text/plain",
                schema = @Schema(type = "string"),
                examples = @ExampleObject(value = "192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省 / 广州市\n")),
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "204",
            description = "The supplied revision equals the current revision. No body is returned.",
            content = @Content,
            headers = @Header(
                name = "X-BTN-ContentVersion",
                description = "Current ruleset revision. Preserve the value verbatim for the next request.",
                schema = @Schema(type = "string", example = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")))
    @ApiResponse(
            responseCode = "403",
            description = "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/ruleIpPermissivelist")
    public ResponseEntity<@NotNull String> ipPermissiveList(
            @Parameter(
                name = "rev",
                in = ParameterIn.QUERY,
                description = "Previously received X-BTN-ContentVersion value. Use an empty value for a first fetch.",
                required = true,
                schema = @Schema(type = "string"),
                example = "\"\"")
            @RequestParam("rev") String version
    ) throws NoSuchAlgorithmException, PowCaptchaFailureException {
        if (configService.booleanValue("ruleIpPermissivelist", "powCaptcha")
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
        boolean enabled = configService.booleanValue("ruleIpPermissivelist", "enabled");
        if (!enabled) {
            String emptyVersion = HexUtil.bytesToHex(MessageDigest.getInstance("SHA-256").digest());
            if (Objects.equals(emptyVersion, version)) {
                return ResponseEntity.noContent().header("X-BTN-ContentVersion", emptyVersion).build();
            }
            return ResponseEntity.status(200).header("X-BTN-ContentVersion", emptyVersion)
                    .contentType(MediaType.TEXT_PLAIN).body("");
        }
        var policy = RuleSubscriptionService.resolvePolicy(userapp);
        return serveIpList(
                "ip_permissivelist",
                version,
                policy,
                RedisKeyConstant.RULE_IP_PERMISSIVELIST_VERSION,
                RedisKeyConstant.RULE_IP_PERMISSIVELIST_VALUE,
                effectivePermissiveProviders(),
                IPPermissiveListRuleProvider::getVersion,
                IPPermissiveListRuleProvider::getContent
        );
    }

    private List<IPDenyListRuleProvider> effectiveDenyProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.denyListProviders()
                : (ipDenyListRuleProviders == null ? List.of() : ipDenyListRuleProviders);
    }

    private List<IPAllowListRuleProvider> effectiveAllowProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.allowListProviders()
                : (ipAllowListRuleProviders == null ? List.of() : ipAllowListRuleProviders);
    }

    private List<IPPermissiveListRuleProvider> effectivePermissiveProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.permissiveListProviders()
                : (ipPermissiveListRuleProviders == null ? List.of() : ipPermissiveListRuleProviders);
    }

    private <T> ResponseEntity<@NotNull String> serveIpList(
            String ruleType,
            String requestedVersion,
            RuleSubscriptionService.FilterPolicy policy,
            RedisKeyConstant versionKey,
            RedisKeyConstant valueKey,
            List<T> providers,
            Function<T, String> versionFn,
            Function<T, String> contentFn
    ) throws NoSuchAlgorithmException {
        String profileHash = policy.cacheProfileHash();
        if (ruleSnapshotCache != null) {
            String cachedVersion = ruleSnapshotCache.getVersion(versionKey, profileHash);
            if (cachedVersion != null) {
                if (Objects.equals(cachedVersion, requestedVersion)) {
                    return ResponseEntity.noContent().header("X-BTN-ContentVersion", cachedVersion).build();
                }
                String cachedValue = ruleSnapshotCache.getValue(valueKey, profileHash);
                if (cachedValue != null) {
                    return ResponseEntity.status(200).header("X-BTN-ContentVersion", cachedVersion)
                            .contentType(MediaType.TEXT_PLAIN).body(cachedValue);
                }
            }
        }

        MessageDigest versionDigest = MessageDigest.getInstance("SHA-256");
        if (profileHash != null) {
            versionDigest.update(("filter:" + profileHash).getBytes(StandardCharsets.UTF_8));
        }
        String filteredManualContent = null;
        if (policy.allEnabled()) {
            for (T provider : providers) {
                var v = versionFn.apply(provider);
                if (v == null) continue;
                versionDigest.update(v.getBytes(StandardCharsets.UTF_8));
            }
        } else {
            for (T provider : providers) {
                String source = RuleSubscriptionService.providerSource(provider);
                if ("manual".equals(source)) {
                    if (ruleService != null) {
                        filteredManualContent = ruleService.manualIpList(
                                ruleType,
                                category -> policy.allows(RuleSubscriptionService.manualKey(ruleType, category)),
                                category -> policy.allows(RuleSubscriptionService.ipTagKey(ruleType, category))
                        );
                        String manualVer = Hashing.crc32c()
                                .hashString(filteredManualContent, StandardCharsets.UTF_8)
                                .toString();
                        versionDigest.update(manualVer.getBytes(StandardCharsets.UTF_8));
                    }
                    continue;
                }
                if (!policy.allows(RuleSubscriptionService.providerKey(ruleType, source))) {
                    continue;
                }
                var v = versionFn.apply(provider);
                if (v == null) continue;
                versionDigest.update(v.getBytes(StandardCharsets.UTF_8));
            }
        }

        byte[] digest = versionDigest.digest();
        String listVersion = HexUtil.bytesToHex(digest);
        if (ruleSnapshotCache == null && Objects.equals(listVersion, requestedVersion)) {
            return ResponseEntity.noContent().header("X-BTN-ContentVersion", listVersion).build();
        }

        StringJoiner joiner = new StringJoiner("\n\n");
        if (policy.allEnabled()) {
            for (T provider : providers) {
                var content = contentFn.apply(provider);
                if (content != null && !content.isBlank()) {
                    joiner.add(content);
                }
            }
        } else {
            for (T provider : providers) {
                String source = RuleSubscriptionService.providerSource(provider);
                if ("manual".equals(source)) {
                    if (filteredManualContent != null && !filteredManualContent.isBlank()) {
                        joiner.add(filteredManualContent);
                    }
                    continue;
                }
                if (!policy.allows(RuleSubscriptionService.providerKey(ruleType, source))) {
                    continue;
                }
                var content = contentFn.apply(provider);
                if (content != null && !content.isBlank()) {
                    joiner.add(content);
                }
            }
        }

        String body = joiner.toString();
        if (ruleSnapshotCache != null) {
            ruleSnapshotCache.putSnapshot(versionKey, valueKey, profileHash, listVersion, body);
        }
        if (Objects.equals(listVersion, requestedVersion)) {
            return ResponseEntity.noContent().header("X-BTN-ContentVersion", listVersion).build();
        }
        return ResponseEntity.status(200).header("X-BTN-ContentVersion", listVersion)
                .contentType(MediaType.TEXT_PLAIN).body(body);
    }

    @Component
    public static class IpDenyListBtnModule extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("ruleIpDenylist", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("ruleIpDenylist", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("ruleIpDenylist", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("ruleIpDenylist", "powCaptcha");
        }

        @Override
        public String getConfigKey() {
            return "ip_denylist";
        }
    }

    @Component
    public static class IpAllowListBtnModule extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("ruleIpAllowlist", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("ruleIpAllowlist", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("ruleIpAllowlist", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("ruleIpAllowlist", "powCaptcha");
        }

        @Override
        public String getConfigKey() {
            return "ip_allowlist";
        }
    }

    @Component
    public static class IpPermissiveListBtnModule extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("ruleIpPermissivelist", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("ruleIpPermissivelist", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("ruleIpPermissivelist", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("ruleIpPermissivelist", "powCaptcha");
        }

        @JsonIgnore
        @Override
        public boolean isEnabled() {
            return booleanValue("ruleIpPermissivelist", "enabled");
        }

        @Override
        public String getConfigKey() {
            return "ip_permissivelist";
        }
    }
}
