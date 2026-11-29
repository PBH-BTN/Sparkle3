package com.ghostchu.btn.sparkle.controller.ping;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnConfig;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.service.IUserappConfigService;
import com.ghostchu.btn.sparkle.service.btn.BtnRouteResolver;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.btnability.DynamicSparkleBtnAbility;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Slf4j
@RestController
@BtnApplicationSecurity
public class PingConfigController extends BasePingController {
    @Autowired
    private IUserappConfigService userappConfigService;
    @Autowired
    private BtnRouteResolver routeResolver;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BtnRuntimeConfigService configService;

    @Operation(
            summary = "Read BTN protocol configuration and capabilities",
            description = "Returns the allowed BTN protocol-version range, feature endpoints, and proof-of-work requirements. Sparkle "
                    + "substitutes the selected root URL into templated endpoints. Set forceRoute to chinamainland or global to override "
                    + "source-IP routing. Suspended applications can still retrieve configuration. Send BTN application credentials. For "
                    + "automatic registration or login, when enabled, send the installation ID with the placeholder pair example-app-id "
                    + "and example-app-secret. Legacy credential placements are listed under security.")
    @ApiResponse(
            responseCode = "200",
            description = "BTN client configuration for the application.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BtnConfig.class),
                examples = @ExampleObject(value = """
                    {
                      "ability": {
                        "reconfigure": {
                          "config_key": "reconfigure",
                          "interval": 3600000,
                          "random_initial_delay": 600000,
                          "version": "123e4567-e89b-42d3-a456-426614174000"
                        },
                        "submit_bans": {
                          "config_key": "submit_bans",
                          "endpoint": "https://sparkle.example/ping/syncBanHistory",
                          "interval": 900000,
                          "pow_captcha": true,
                          "random_initial_delay": 15000
                        }
                      },
                      "max_protocol_version": 20,
                      "min_protocol_version": 20,
                      "proof_of_work_captcha": {
                        "endpoint": "https://sparkle.example/ping/captcha/createSession"
                      }
                    }
                    """)),
            headers = @Header(
                name = "Cache-Control",
                description = "Revalidate configuration before using a cached response.",
                schema = @Schema(type = "string", example = "no-cache")))
    @ApiResponse(
            responseCode = "403",
            description = "The request did not supply a complete BTN credential.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ping/config")
    public ResponseEntity<@NotNull String> config(
            @Parameter(
                name = "forceRoute",
                in = ParameterIn.QUERY,
                description = "Use chinamainland for the mainland-optimized URL or global for the main URL. Omission and unrecognized values use "
                        + "the source IP and server settings.",
                schema = @Schema(type = "string"),
                example = "global")
            @RequestParam(value = "forceRoute", required = false) String forceRoute
    ) throws UserApplicationNotFoundException, AccessDeniedException {
        Userapp userapp = verifyUserApplicationFailSafe();
        BtnConfig config;
        if (userapp == null) {
            config = userappConfigService.configAnonymousUserapp();
        } else {
            config = userappConfigService.configLoggedInUserapp(userapp);
        }
        if (forceRoute == null) {
            forceRoute = ""; // go default case
        }
        String routeUrl = switch (forceRoute) {
            case "chinamainland" -> configService.text("rootUrls", "chnRootUrl");
            case "global" -> configService.text("rootUrls", "rootUrl");
            default -> routeResolver.resolve(request.getRemoteAddr());
        };
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .contentType(MediaType.APPLICATION_JSON)
                .body(objectMapper.writeValueAsString(config).replace("{rooturl}", routeUrl));
    }

    @Component
    public static class ReconfigureAbility extends DynamicSparkleBtnAbility {
        private final String version = UUID.randomUUID().toString();

        @JsonProperty("interval")
        @Schema(description = "Recommended interval between requests in milliseconds.", minimum = "0")
        public long getInterval() {
            return longValue("reconfigure", "interval");
        }

        @JsonProperty("random_initial_delay")
        @Schema(description = "Maximum initial request delay in milliseconds.", minimum = "0")
        public long getRandomInitialDelay() {
            return longValue("reconfigure", "randomInitialDelay");
        }

        @JsonProperty("version")
        @Schema(description = "Configuration revision for the current server process.", format = "uuid")
        public String getVersion() {
            return version;
        }

        @Override
        public String getConfigKey() {
            return "reconfigure";
        }
    }
}
