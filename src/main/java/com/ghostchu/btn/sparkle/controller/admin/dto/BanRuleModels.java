package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

public final class BanRuleModels {
    private BanRuleModels() {}

    public record Networks(@Schema(description = "One to 500 IPv4 /24 or IPv6 /56 network addresses") List<String> networks) {}
    public record NewRule(@Schema(description = "Name of the new manual IP deny rule") String category,
                          @Schema(description = "One to 500 IPv4 /24 or IPv6 /56 network addresses") List<String> networks) {}
    public record Choice(@Schema(description = "Decimal rule ID") String id,
                         @Schema(description = "Manual rule category") String category) {}
    public record Hit(@Schema(description = "Rule preview source key") String source,
                      @Schema(description = "Manual category, absent for generated rules") String category) {}
    public record Coverage(@Schema(description = "Available manual IP deny rules") List<Choice> choices,
                           @Schema(description = "Full network matches by submitted CIDR") Map<String, List<Hit>> matches) {}
    public record Added(@Schema(description = "Decimal rule ID") String id,
                        @Schema(description = "Number of new entries saved") int added) {}
}
