package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public final class UserApiTokenModels {
    private UserApiTokenModels() {
    }

    public record CreateApiTokenRequest(
            @Schema(description = "Token name. Leading and trailing whitespace is removed. Control characters are rejected.",
                    minLength = 1, maxLength = 80, requiredMode = REQUIRED, example = "Reporting script")
            String name,
            @Schema(description = "Future expiration time with a UTC offset, no later than year 9999. Omit or pass null for a token without expiration.",
                    format = "date-time", nullable = true)
            OffsetDateTime expiresAt
    ) {
    }

    public record ApiTokenSummary(
            @Schema(description = "Identifier used to revoke this token", format = "uuid", requiredMode = REQUIRED)
            UUID id,
            @Schema(description = "Token name chosen at creation", maxLength = 80, requiredMode = REQUIRED)
            String name,
            @Schema(description = "First 12 characters of the token for recognition", minLength = 12, maxLength = 12,
                    requiredMode = REQUIRED, example = "sbt_KvL5x9qp")
            String prefix,
            @Schema(description = "Creation time in UTC", format = "date-time", requiredMode = REQUIRED)
            OffsetDateTime createdAt,
            @Schema(description = "Expiration time in UTC or null for a token without expiration",
                    format = "date-time", nullable = true, requiredMode = REQUIRED)
            OffsetDateTime expiresAt
    ) {
    }

    public record CreatedApiToken(
            @Schema(description = "Identifier used to revoke this token", format = "uuid", requiredMode = REQUIRED)
            UUID id,
            @Schema(description = "Token name chosen at creation", maxLength = 80, requiredMode = REQUIRED)
            String name,
            @Schema(description = "First 12 characters of the token for recognition", minLength = 12, maxLength = 12,
                    requiredMode = REQUIRED, example = "sbt_KvL5x9qp")
            String prefix,
            @Schema(description = "Creation time in UTC", format = "date-time", requiredMode = REQUIRED)
            OffsetDateTime createdAt,
            @Schema(description = "Expiration time in UTC or null for a token without expiration",
                    format = "date-time", nullable = true, requiredMode = REQUIRED)
            OffsetDateTime expiresAt,
            @Schema(description = "Full bearer credential. Save it when created. It cannot be retrieved afterwards.",
                    pattern = "sbt_[A-Za-z0-9_-]{43}", requiredMode = REQUIRED)
            String token
    ) {

        @Override
        public String toString() {
            return "CreatedApiToken[id=" + id + "]";
        }
    }
}
