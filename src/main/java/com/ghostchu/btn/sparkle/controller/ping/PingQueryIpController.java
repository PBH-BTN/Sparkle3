package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@BtnApplicationSecurity
public class PingQueryIpController extends BasePingController {
    @Autowired
    private QueryIpServiceImpl queryIpService;
    @Autowired
    private BtnRuntimeConfigService configService;

    @Operation(
            summary = "Read BTN IP statistics",
            description = "Private swarm data requires an active application owned by an administrator or moderator. Returns the legacy BTN IP statistics for an address or CIDR. Results include recent ban, swarm, traffic, and "
                    + "torrent aggregates, plus plain-text labels and details suitable for clients that localize labels. Send BTN "
                    + "application credentials. For automatic registration or login, when enabled, send the installation ID with the "
                    + "placeholder pair example-app-id and example-app-secret. Legacy credential placements are listed under security. "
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
            description = "IP statistics for the requested scope and the instance's configured windows.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = IpQueryResult.class),
                examples = @ExampleObject(value = """
                    {
                      "bans": {
                        "duration": 604800000,
                        "records": [],
                        "total": 0
                      },
                      "color": "#808080",
                      "label_details": [],
                      "labels": [],
                      "swarms": {
                        "concurrent_download_torrents_count": 0,
                        "concurrent_seeding_torrents_count": 0,
                        "duration": 900000,
                        "records": [],
                        "total": 0
                      },
                      "torrents": {
                        "count": 0,
                        "duration": 604800000
                      },
                      "traffic": {
                        "duration": 604800000,
                        "from_peer_traffic": 0,
                        "share_ratio": 0.0,
                        "to_peer_traffic": 0
                      }
                    }
                    """)))
    @ApiResponse(
            responseCode = "400",
            description = "The address or CIDR is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/queryIp")
    public ResponseEntity<QueryIpServiceImpl.@NotNull IpQueryResult> queryIp(
            @Parameter(
                name = "ip",
                in = ParameterIn.QUERY,
                description = "IPv4 or IPv6 address, or an IPv4 /8–/32 or IPv6 /32–/128 CIDR.",
                required = true,
                schema = @Schema(type = "string"),
                example = "192.0.2.1")
            @RequestParam String ip
    ) throws AccessDeniedException, PowCaptchaFailureException, UserApplicationNotFoundException {
        if (configService.booleanValue("queryIp", "powCaptcha") && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        return ResponseEntity.ok(safeQuery(ip, verifyUserApplicationForRead(true), false));
    }

    @Operation(
            summary = "Read BTN IP widget statistics",
            description = "Private swarm data requires an active application owned by an administrator or moderator. Returns the IP statistics consumed by the embedded BTN widget. This route uses the application credential without "
                    + "a proof-of-work challenge. Send BTN application credentials. For automatic registration or login, when enabled, "
                    + "send the installation ID with the placeholder pair example-app-id and example-app-secret. Legacy credential "
                    + "placements are listed under security.")
    @ApiResponse(
            responseCode = "200",
            description = "IP statistics for the requested scope and the instance's configured windows.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = IpQueryResult.class),
                examples = @ExampleObject(value = """
                    {
                      "bans": {
                        "duration": 604800000,
                        "records": [],
                        "total": 0
                      },
                      "color": "#808080",
                      "label_details": [],
                      "labels": [],
                      "swarms": {
                        "concurrent_download_torrents_count": 0,
                        "concurrent_seeding_torrents_count": 0,
                        "duration": 900000,
                        "records": [],
                        "total": 0
                      },
                      "torrents": {
                        "count": 0,
                        "duration": 604800000
                      },
                      "traffic": {
                        "duration": 604800000,
                        "from_peer_traffic": 0,
                        "share_ratio": 0.0,
                        "to_peer_traffic": 0
                      }
                    }
                    """)))
    @ApiResponse(
            responseCode = "400",
            description = "The address or CIDR is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The request did not supply a complete BTN credential.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/queryIp/widget/data")
    public ResponseEntity<QueryIpServiceImpl.@NotNull IpQueryResult> queryIpWidget(
            @Parameter(
                name = "ip",
                in = ParameterIn.QUERY,
                description = "IPv4 or IPv6 address, or an IPv4 /8–/32 or IPv6 /32–/128 CIDR.",
                required = true,
                schema = @Schema(type = "string"),
                example = "192.0.2.1")
            @RequestParam String ip
    )
            throws AccessDeniedException, UserApplicationNotFoundException {
        return ResponseEntity.ok(safeQuery(ip, verifyUserApplicationForRead(true), true));
    }

    private QueryIpServiceImpl.IpQueryResult safeQuery(String ip, Userapp app, boolean widget) {
        try {
            return widget ? queryIpService.queryForDisplay(ip, app) : queryIpService.queryIp(ip, app);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }

    @Component
    public static class IpQueryBtnModule extends DynamicSparkleBtnAbility {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL used for this BTN capability.", format = "uri")
        public String getEndpoint() {
            return text("queryIp", "endpoint");
        }

        @JsonProperty("pow_captcha")
        @Schema(description = "Whether requests for this capability require proof of work.")
        public boolean isPowCaptcha() {
            return booleanValue("queryIp", "powCaptcha");
        }

        @JsonProperty("lookup_endpoint")
        @Schema(description = "Absolute URL for detailed IP address and CIDR lookup.", format = "uri")
        public String getLookupEndpoint() {
            return text("queryIp", "lookupEndpoint");
        }

        @JsonProperty("comments_endpoint")
        @Schema(description = "Absolute URL used to list or publish IP comments.", format = "uri")
        public String getCommentsEndpoint() {
            return text("queryIp", "commentsEndpoint");
        }

        @JsonProperty("comment_counts_endpoint")
        @Schema(description = "Absolute URL used to count comments for a batch of addresses.", format = "uri")
        public String getCommentCountsEndpoint() {
            return text("queryIp", "commentCountsEndpoint");
        }

        @JsonProperty("comment_counts_pow_captcha")
        @Schema(description = "Whether batch comment counts require proof of work.")
        public boolean isCommentCountsPowCaptcha() {
            return booleanValue("queryIp", "commentCountPowCaptcha");
        }

        @JsonProperty("iframe_endpoint")
        @Schema(description = "Absolute URL of the embeddable IP lookup widget.", format = "uri")
        public String getIframeEndpoint() {
            return text("queryIp", "iframeEndpoint");
        }

        @Override
        public String getConfigKey() {
            return "ip_query";
        }
    }

}
