package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

@Getter
@Schema(description = "Points award source.", enumAsRef = true)
public enum PointCategory {
    @Schema(description = "Daily Sparkle account sign-in.")
    LOGIN(PointComponent.FIXED),
    @Schema(description = "Daily activity from a distinct BTN application.")
    ACTIVE_APP(PointComponent.FIXED),
    @Schema(description = "Participating through an online BTN application.")
    APP_ONLINE(PointComponent.FIXED),
    @Schema(description = "Accepted ban history observations.")
    BAN_HISTORY(PointComponent.FIXED),
    @Schema(description = "Accepted swarm observations.")
    SWARM_TRACKER(PointComponent.FIXED),
    @Schema(description = "Downloading BTN rules.")
    RULES_FETCH(PointComponent.FIXED),
    @Schema(description = "Accepted BTN keepalive reports.")
    KEEPALIVE(PointComponent.FIXED),
    @Schema(description = "Reporting peers that matched an eligible BTN rule.")
    RULE_HIT_IP(PointComponent.FIXED),
    @Schema(description = "Traffic uploaded before a reported ban.")
    WASTED_UPLOAD(PointComponent.FIXED),
    @Schema(description = "Qualifying upload traffic while seeding.")
    DYNAMIC_SEED_UPLOAD(PointComponent.DYNAMIC),
    @Schema(description = "Qualifying download traffic.")
    DYNAMIC_DOWNLOAD(PointComponent.DYNAMIC),
    @Schema(description = "Qualifying contribution to a high-activity swarm.")
    DYNAMIC_HOT_PEER(PointComponent.DYNAMIC);

    private final PointComponent component;

    PointCategory(PointComponent component) {
        this.component = component;
    }
}
