package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBanPing;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.mq.BtnIngestionMqPipeline;
import com.ghostchu.btn.sparkle.service.BtnReportVolumeService;
import com.ghostchu.btn.sparkle.service.IBanHistoryService;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.moderation.ContentModerationService;
import com.ghostchu.btn.sparkle.service.moderation.BanStructuredData;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@BtnApplicationSecurity
@Slf4j
public class PingSubmitBansController extends BasePingController {
    @Autowired
    private IBanHistoryService banHistoryService;
    @Autowired
    private IClientDiscoveryService clientDiscoveryService;
    @Autowired
    private BtnRuntimeConfigService configService;
    @Autowired
    private ContentModerationService contentModeration;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BtnReportVolumeService reportVolume;
    @Autowired(required = false)
    private BtnIngestionMqPipeline btnIngestionMqPipeline;

    @Operation(
            summary = "Submit BTN ban history",
            description = "Accepts a batch of ban reports from the BTN application. Sparkle drops records with non-public addresses or "
                    + "content rejected by moderation and records client discovery from the remaining observations. Send BTN application "
                    + "credentials. For automatic registration or login, when enabled, send the installation ID with the placeholder "
                    + "pair example-app-id and example-app-secret. Legacy credential placements are listed under security. When proof of "
                    + "work is enabled for this capability, obtain a new challenge and send its ID and Base64-encoded nonce in the "
                    + "X-BTN-PowID and X-BTN-PowSolution headers.",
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
            description = "Ban batch processed. No per-record results are returned.",
            content = @Content)
    @ApiResponse(
            responseCode = "400",
            description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing, the BTN application has been suspended, or the required proof-of-work "
                    + "challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @PostMapping("/ping/syncBanHistory")
    public ResponseEntity<@NotNull String> onBansSync(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Object with a bans array. Report structured_data as JSON-encoded text.",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = BtnBanPing.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "bans": [
                                        {
                                          "ban_at": "2026-01-01T12:00:00Z",
                                          "description": "Example ban",
                                          "downloader_progress": 1.0,
                                          "from_peer_traffic": 1024,
                                          "module": "example-module",
                                          "peer_client_name": "Example client",
                                          "peer_flag": "I",
                                          "peer_id": "-EX0001-abcdefgh1234",
                                          "peer_ip": "192.0.2.1",
                                          "peer_port": 51413,
                                          "peer_progress": 0.4,
                                          "rule": "example-rule",
                                          "structured_data": "{\\"observations\\":3}",
                                          "to_peer_traffic": 4096,
                                          "torrent_identifier": "0123456789abcdef0123456789abcdef01234567",
                                          "torrent_is_private": false,
                                          "torrent_size": 1048576
                                        }
                                      ]
                                    }
                                    """)))
            @RequestBody BtnBanPing ping
    ) throws UserApplicationNotFoundException, UserApplicationBannedException, AccessDeniedException, PowCaptchaFailureException {
        if (configService.booleanValue("syncBanHistory", "powCaptcha")
                && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        Userapp userapp = verifyUserApplicationForSubmission(true);
        var bans = ping.getBans();
        reportVolume.record(BtnReportVolumeService.Module.BAN_HISTORY, userapp.getId(), bans.size());
        var dictionary = contentModeration.snapshot();
        bans.removeIf(ban -> {
            if (!isAcceptablePublicIp(ban.getPeerIp())) {
                log.debug("Reject ban entry with unacceptable IP: {}", ban.getPeerIp());
                return true;
            }
            ban.setPeerId(cutPeerId(sanitizeU0(ban.getPeerId())));
            ban.setPeerClientName(trimNATail(sanitizeU0(ban.getPeerClientName())));
            ban.setModule(sanitizeU0(ban.getModule()));
            ban.setRule(sanitizeU0(ban.getRule()));
            ban.setPeerFlag(sanitizeU0(ban.getPeerFlag()));
            ban.setStructuredData(sanitizeU0(ban.getStructuredData()));
            ban.setDescription(sanitizeU0(ban.getDescription()));
            if (dictionary.enabled()) {
                if (dictionary.matches(ban.getPeerClientName()) || dictionary.matches(ban.getModule())
                        || dictionary.matches(ban.getRule()) || dictionary.matches(ban.getDescription())) {
                    contentModeration.recordBanHit();
                    return true;
                }
                var structuredData = BanStructuredData.parse(objectMapper, ban.getStructuredData());
                if (dictionary.matchesJson(structuredData)) {
                    contentModeration.recordBanHit();
                    return true;
                }
                ban.setParsedStructuredData(structuredData);
            }
            return false;
        });
        var discoveryPeers = bans.stream().map(ban -> Pair.of(ban.getPeerId(), ban.getPeerClientName())).toList();
        if (btnIngestionMqPipeline != null && btnIngestionMqPipeline.isEnabled()) {
            btnIngestionMqPipeline.publishClientDiscovery(userapp.getId(), discoveryPeers);
            btnIngestionMqPipeline.publishBanIngest(request.getRemoteAddr(), userapp.getId(), userapp.getOwner(), bans);
        } else {
            clientDiscoveryService.handleClientDiscovery(userapp.getId(), discoveryPeers);
            banHistoryService.syncBanHistory(
                    request.getRemoteAddr(),
                    userapp.getId(),
                    userapp.getOwner(),
                    bans
            );
        }
        return ResponseEntity.status(200).build();
    }

    @Component
    public static class SyncBanHistoryBtnAbility extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("syncBanHistory", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("syncBanHistory", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("syncBanHistory", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("syncBanHistory", "powCaptcha");
        }

        @Override
        public String getConfigKey() {
            return "submit_bans";
        }
    }
}
