package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class BanRuleModels {
    private BanRuleModels() {}

    public record Networks(@Schema(description = "One to 500 canonical IPv4 (/8–/32) or IPv6 (/32–/128) CIDR network addresses") List<String> networks) {}
    public record NewRule(@Schema(description = "Name of the new manual IP deny rule") String category,
                          @Schema(description = "One to 500 canonical IPv4 (/8–/32) or IPv6 (/32–/128) CIDR network addresses") List<String> networks,
                          @Schema(description = "Inclusive start, null for immediate activation.") OffsetDateTime startsAt,
                          @Schema(description = "Exclusive end, null for no expiration.") OffsetDateTime endsAt) {}
    public record Choice(@Schema(description = "Decimal rule ID") String id,
                         @Schema(description = "Manual rule category") String category,
                         @Schema(description = "Inclusive rule start, if set.") OffsetDateTime startsAt,
                         @Schema(description = "Exclusive rule end, if set.") OffsetDateTime endsAt) {}
    public record Hit(@Schema(description = "Rule preview source key") String source,
                      @Schema(description = "Manual category, absent for generated rules") String category) {}
    public record Coverage(@Schema(description = "Available manual IP deny rules") List<Choice> choices,
                           @Schema(description = "Full network matches by submitted CIDR") Map<String, List<Hit>> matches) {}
    public record Added(@Schema(description = "Decimal rule ID") String id,
                        @Schema(description = "Number of new entries saved") int added) {}
}
