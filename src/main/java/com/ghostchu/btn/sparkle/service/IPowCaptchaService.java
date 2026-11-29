package com.ghostchu.btn.sparkle.service;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jetbrains.annotations.NotNull;

public interface IPowCaptchaService {
    @NotNull CaptchaChallenge generateSession();

    boolean validateSession(@NotNull String id, String solutionBase64);

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    class CaptchaChallenge {
        @Schema(description = "UUID for the active challenge.", format = "uuid")
        private String id;
        @Schema(description = "Standard Base64 encoding of the sixteen random challenge bytes.", format = "byte")
        private String challengeBase64;
        @Schema(description = "Required number of leading zero bits in the digest.", minimum = "0")
        private int difficultyBits;
        @Schema(description = "Digest algorithm to use for this challenge.", example = "SHA-256")
        private String algorithm;
        @Schema(description = "Challenge expiration as Unix epoch milliseconds.")
        private long expireAt;
    }
}
