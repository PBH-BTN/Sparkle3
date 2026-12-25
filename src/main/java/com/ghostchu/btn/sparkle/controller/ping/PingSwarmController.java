package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarm;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarmPeerPing;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.mq.BtnIngestionMqPipeline;
import com.ghostchu.btn.sparkle.service.BtnReportVolumeService;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.moderation.ContentModerationService;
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

@Slf4j
@RestController
@BtnApplicationSecurity
public class PingSwarmController extends BasePingController {
    @Autowired
    private ISwarmTrackerService swarmTrackerService;
    @Autowired
    private IClientDiscoveryService clientDiscoveryService;
    @Autowired
    private BtnRuntimeConfigService configService;
    @Autowired
    private ContentModerationService contentModeration;
    @Autowired
    private BtnReportVolumeService reportVolume;
    @Autowired(required = false)
    private BtnIngestionMqPipeline btnIngestionMqPipeline;


    @Operation(
            summary = "Submit BTN swarm observations",
            description = "Accepts a batch of swarm observations from the BTN application. Sparkle drops records with non-public addresses "
                    + "or client names rejected by moderation. The remaining observations update swarm history and client discovery. "
                    + "Send BTN application credentials. For automatic registration or login, when enabled, send the installation ID "
                    + "with the placeholder pair example-app-id and example-app-secret. Legacy credential placements are listed under "
                    + "security. When proof of work is enabled for this capability, obtain a new challenge and send its ID and "
                    + "Base64-encoded nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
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
            description = "Swarm batch processed. No per-record results are returned.",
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
    @PostMapping("/ping/syncSwarm")
    public ResponseEntity<@NotNull String> onSwarmSync(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Object with a swarms array of peer observations, with cumulative traffic counts and their increments in bytes.",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = BtnSwarmPeerPing.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "swarms": [
                                        {
                                          "downloader": "Example downloader",
                                          "downloader_progress": 1.0,
                                          "first_time_seen": "2026-01-01T11:59:00Z",
                                          "from_peer_traffic": 1024,
                                          "from_peer_traffic_offset": 512,
                                          "last_time_seen": "2026-01-01T12:00:00Z",
                                          "peer_client_name": "Example client",
                                          "peer_id": "-EX0001-abcdefgh1234",
                                          "peer_ip": "2001:db8::1",
                                          "peer_last_flags": "I",
                                          "peer_port": 51413,
                                          "peer_progress": 0.7,
                                          "to_peer_traffic": 4096,
                                          "to_peer_traffic_offset": 1024,
                                          "torrent_identifier": "0123456789abcdef0123456789abcdef01234567",
                                          "torrent_is_private": false,
                                          "torrent_size": 1048576
                                        }
                                      ]
                                    }
                                    """)))
            @RequestBody BtnSwarmPeerPing ping
    ) throws UserApplicationNotFoundException, UserApplicationBannedException, AccessDeniedException, PowCaptchaFailureException {
        if (configService.booleanValue("syncSwarm", "powCaptcha")
                && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        Userapp userapp = verifyUserApplicationForSubmission(true);
        var swarms = ping.getSwarms();
        reportVolume.record(BtnReportVolumeService.Module.SWARM, userapp.getId(), swarms.size());
        var dictionary = contentModeration.snapshot();
        swarms.removeIf(swarm -> {
            if (!isAcceptablePublicIp(swarm.getPeerIp())) {
                log.debug("Reject swarm peer with unacceptable IP: {}", swarm.getPeerIp());
                return true;
            }
            if (!isAcceptableSwarm(swarm)) {
                log.debug("Reject swarm peer with unaccaptable data: {}", swarm);
                return true;
            }
            swarm.setDownloader(sanitizeU0(swarm.getDownloader()));
            swarm.setPeerId(cutPeerId(sanitizeU0(swarm.getPeerId())));
            swarm.setClientName(trimNATail(sanitizeU0(swarm.getClientName())));
            swarm.setPeerLastFlags(sanitizeU0(swarm.getPeerLastFlags()));
            if (dictionary.matches(swarm.getDownloader()) || dictionary.matches(swarm.getClientName())) {
                contentModeration.recordSwarmHit();
                return true;
            }
            return false;
        });
        var discoveryPeers = swarms.stream().map(ban -> Pair.of(ban.getPeerId(), ban.getClientName())).toList();
        if (btnIngestionMqPipeline != null && btnIngestionMqPipeline.isEnabled()) {
            btnIngestionMqPipeline.publishSwarmIngest(userapp.getId(), userapp.getOwner(), swarms);
            btnIngestionMqPipeline.publishClientDiscovery(userapp.getId(), discoveryPeers);
        } else {
            swarmTrackerService.syncSwarm(userapp.getId(), userapp.getOwner(), swarms);
            clientDiscoveryService.handleClientDiscovery(userapp.getId(), discoveryPeers);
        }
        return ResponseEntity.status(200).build();
    }

    @SuppressWarnings("RedundantIfStatement")
    private boolean isAcceptableSwarm(BtnSwarm swarm) {
        // 检查 PeerId 是否有效
        if (swarm.getPeerId() != null && !swarm.getPeerId().isBlank())
            return true;
        // 检查 ClientName 是否有效
        if (swarm.getClientName() != null && !swarm.getClientName().isBlank())
            return true;
        // 检查有任何流量
        if (swarm.getToPeerTraffic() > 0 || swarm.getFromPeerTraffic() > 0)
            return true;
        // 或者是 offset
        if (swarm.getToPeerTrafficOffset() > 0 || swarm.getFromPeerTrafficOffset() > 0)
            return true;
        // 检查有任何进度
        if (swarm.getPeerProgress() > 0)
            return true;
        return false; // 如果没有任何有效信息，则认为不接受
    }

    @Component
    public static class SwarmSyncBtnAbility extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("syncSwarm", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("syncSwarm", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("syncSwarm", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("syncSwarm", "powCaptcha");
        }

        @Override
        public String getConfigKey() {
            return "submit_swarm";
        }
    }
}
