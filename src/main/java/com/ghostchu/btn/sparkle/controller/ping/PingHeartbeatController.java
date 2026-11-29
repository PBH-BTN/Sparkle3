package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.service.BtnReportVolumeService;
import com.ghostchu.btn.sparkle.service.IUserappsHeartbeatService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;

@RestController
@BtnApplicationSecurity
@Slf4j
public class PingHeartbeatController extends BasePingController {
    @Autowired
    private IUserappsHeartbeatService heartbeatService;
    @Autowired
    private BtnRuntimeConfigService configService;
    @Autowired
    private BtnReportVolumeService reportVolume;

    @Operation(
            summary = "Report a BTN application heartbeat",
            description = "Records one heartbeat for the application and returns the source IP observed by Sparkle. Send a JSON object. The "
                    + "server accepts ifaddr for client compatibility and records the observed address. Send BTN application "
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
            description = "The externally observed source IP address.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ServerResponse.class),
                examples = @ExampleObject(value = "{\"external_ip\": \"192.0.2.1\"}")))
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
    @PostMapping("/ping/heartbeat")
    public ResponseEntity<@NotNull ServerResponse> onBansSync(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "Heartbeat request. ifaddr carries the client's local interface address when supplied.",
                required = true,
                content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = IfAddrDto.class),
                examples = @ExampleObject(value = "{\"ifaddr\": \"192.168.1.12\"}")))
            @RequestBody IfAddrDto dto
    ) throws UserApplicationNotFoundException, UserApplicationBannedException, AccessDeniedException, PowCaptchaFailureException {
        if (configService.booleanValue("heartbeat", "powCaptcha")
                && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        Userapp userapp = verifyUserApplicationForSubmission(false);
        reportVolume.record(BtnReportVolumeService.Module.HEARTBEAT, userapp.getId(), 1);
        heartbeatService.onHeartBeat(
                userapp.getId(),
                userapp.getOwner(),
                InetAddress.ofLiteral(request.getRemoteAddr())
        );
        return ResponseEntity.ok(new ServerResponse(request.getRemoteAddr()));
    }

    @AllArgsConstructor
    @Data
    public static class ServerResponse {
        @JsonProperty("external_ip")
        @Schema(description = "Source IPv4 or IPv6 address observed by the server.", example = "192.0.2.1")
        private String externalIp;
    }


    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class IfAddrDto {
        @JsonProperty("ifaddr")
        @Schema(description = "Client's local interface address when supplied. The server records the observed request address.")
        private String ifaddr;
    }

    @Component
    public static class HeartbeatBtnAbility extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("heartbeat", "endpoint");
        }

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("heartbeat", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("heartbeat", "randomInitialDelay");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("heartbeat", "powCaptcha");
        }

        @JsonProperty("multi_if")
        @Schema(description = "Whether the client may send heartbeats from multiple interfaces.")
        public boolean isMultiIf() {
            return booleanValue("heartbeat", "multiIf");
        }

        @Override
        public String getConfigKey() {
            return "heartbeat";
        }
    }
}
