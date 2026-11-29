package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.service.IPowCaptchaService.CaptchaChallenge;
import com.ghostchu.btn.sparkle.service.IPowCaptchaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PingCaptchaController extends BasePingController {
    @Autowired
    private IPowCaptchaService powCaptchaService;

    @Operation(
            summary = "Create a BTN proof-of-work challenge",
            description = "Creates an unauthenticated proof-of-work challenge usable for capabilities that enable proof of work. Decode "
                    + "challengeBase64, append the chosen nonce bytes, and hash the combined bytes using algorithm. The digest must "
                    + "start with difficultyBits zero bits. The server invalidates the challenge after a valid solution or after twenty "
                    + "minutes.")
    @ApiResponse(
            responseCode = "200",
            description = "A fresh proof-of-work challenge and its expiry time.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = CaptchaChallenge.class),
                examples = @ExampleObject(value = """
                    {
                      "algorithm": "SHA-256",
                      "challengeBase64": "AAECAwQFBgcICQoLDA0ODw==",
                      "difficultyBits": 20,
                      "expireAt": 1782130800000,
                      "id": "123e4567-e89b-42d3-a456-426614174000"
                    }
                    """)),
            headers = @Header(
                name = "Cache-Control",
                description = "Challenges must be fetched fresh.",
                schema = @Schema(type = "string", example = "no-cache")))
    @GetMapping("/ping/captcha/createSession")
    public ResponseEntity<IPowCaptchaService.@NotNull CaptchaChallenge> createSession() {
        return ResponseEntity.ok().cacheControl(CacheControl.noCache()).body(powCaptchaService.generateSession());
    }
}
