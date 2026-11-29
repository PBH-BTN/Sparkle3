package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

public final class HomepageIpFlagModels {
    private HomepageIpFlagModels() {
    }

    public record DailyIpFlags(
            @Schema(description = "UTC date of the observations in YYYY-MM-DD form.", format = "date") String day,
            @Schema(description = "Distinct IP counts by flag for this day. An IP can contribute to several counts. "
                    + "Keys are omitted when their corresponding count is unavailable.", implementation = IpFlagCounts.class)
            Map<String, Long> counts
    ) { }

    @Schema(additionalPropertiesSchema = Long.class)
    private record IpFlagCounts(
            @Schema(description = "Distinct observed IP addresses.", minimum = "0") Long total,
            @Schema(description = "IP addresses observed on incoming connections.", minimum = "0") Long incoming,
            @Schema(description = "IP addresses observed while the peer was choked.", minimum = "0") Long peerChoked,
            @Schema(description = "IP addresses observed while the peer was unchoked.", minimum = "0") Long peerUnchoked,
            @Schema(description = "IP addresses observed while the reporting client was choked.", minimum = "0") Long clientChoked,
            @Schema(description = "IP addresses observed while the reporting client was unchoked.", minimum = "0") Long clientUnchoked,
            @Schema(description = "IP addresses with the not-interested flag.", minimum = "0") Long notInterested,
            @Schema(description = "IP addresses with the unknown flag.", minimum = "0") Long unknown,
            @Schema(description = "IP addresses with the optimistic unchoke flag.", minimum = "0") Long optimisticUnchoke,
            @Schema(description = "IP addresses discovered through DHT.", minimum = "0") Long dht,
            @Schema(description = "IP addresses discovered through peer exchange.", minimum = "0") Long pex,
            @Schema(description = "IP addresses discovered through local service discovery.", minimum = "0") Long lsd,
            @Schema(description = "IP addresses without a DHT, PEX or LSD discovery flag.", minimum = "0") Long trackerOrOther,
            @Schema(description = "IP addresses observed using RC4 encryption.", minimum = "0") Long rc4,
            @Schema(description = "IP addresses with the plaintext transport flag.", minimum = "0") Long plaintext,
            @Schema(description = "IP addresses observed with uTP transport.", minimum = "0") Long utp,
            @Schema(description = "IP addresses without the uTP transport flag.", minimum = "0") Long tcp
    ) { }
}
