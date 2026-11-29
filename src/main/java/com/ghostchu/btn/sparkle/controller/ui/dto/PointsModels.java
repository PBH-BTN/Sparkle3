package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.constants.PointComponent;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class PointsModels {
    private static final String DECIMAL = "^-?[0-9]+$";

    private PointsModels() {
    }

    public record CategoryPoints(
            @Schema(description = "Category credited for this kind of activity.", implementation = PointCategory.class)
            String category,
            @Schema(description = "Points credited in this category today as a decimal string.", pattern = DECIMAL, example = "0")
            String pointsRaw,
            @Schema(description = "Category cap per points day as a decimal string. Null when uncapped.",
                    pattern = DECIMAL, example = "1000", nullable = true)
            String dailyCapRaw,
            @Schema(description = "Whether this category currently awards points.")
            boolean enabled
    ) {
    }

    public record FixedPointsSummary(
            @Schema(description = "All fixed points credited today as a decimal string.", pattern = DECIMAL, example = "0")
            String pointsTodayRaw,
            @Schema(description = "Fixed points credited today in capped categories as a decimal string.", pattern = DECIMAL, example = "0")
            String cappedPointsTodayRaw,
            @Schema(description = "Sum of the daily caps for fixed-point categories as a decimal string.", pattern = DECIMAL, example = "0")
            String dailyCapRaw,
            @Schema(description = "Fixed points earned per hour on average during the last 24 hours.")
            long averagePerHourRaw,
            @Schema(description = "Fixed-point category totals, limits and status.")
            List<CategoryPoints> categories
    ) {
    }

    public record DynamicPointsSummary(
            @Schema(description = "All dynamic points credited today as a decimal string.", pattern = DECIMAL, example = "0")
            String pointsTodayRaw,
            @Schema(description = "Dynamic points earned per hour on average during the last 24 hours.")
            long averagePerHourRaw,
            @Schema(description = "Points credited today for seeding uploads as a decimal string.", pattern = DECIMAL, example = "0")
            String seedUploadPointsTodayRaw,
            @Schema(description = "Points credited today for eligible downloads as a decimal string.", pattern = DECIMAL, example = "0")
            String downloadPointsTodayRaw,
            @Schema(description = "Points credited today for contributions to active swarms as a decimal string.", pattern = DECIMAL, example = "0")
            String hotPeerPointsTodayRaw,
            @Schema(description = "Whether seeding upload points are enabled.")
            boolean seedUploadEnabled,
            @Schema(description = "Whether download points are enabled.")
            boolean downloadEnabled,
            @Schema(description = "Whether active swarm contribution points are enabled.")
            boolean hotPeerEnabled
    ) {
    }

    public record FeatureFlags(
            @Schema(description = "Whether at least one dynamic points category is enabled.")
            boolean dynamicPoints,
            @Schema(description = "Whether swarm peer insights are enabled.")
            boolean swarmPeerInsights,
            @Schema(description = "Whether banned peer insights are enabled.")
            boolean banPeerInsights
    ) {
    }

    public record PointsOverview(
            @Schema(description = "Current points balance as a decimal string.", pattern = DECIMAL, example = "0")
            String balanceRaw,
            @Schema(description = "Fixed points and applicable caps for the current points day.")
            FixedPointsSummary fixed,
            @Schema(description = "Dynamic points for the current points day. Null when dynamic points are disabled.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            DynamicPointsSummary dynamic,
            @Schema(description = "Current availability of dynamic points and peer insight features.")
            FeatureFlags features,
            @Schema(description = "Time Sparkle assembled the overview.")
            OffsetDateTime generatedAt
    ) {
    }

    public record PointsLogEntry(
            @Schema(description = "Ledger entry ID.")
            long id,
            @Schema(description = "Time the award or adjustment occurred.")
            OffsetDateTime occurredAt,
            @Schema(description = "Ledger event identifier. ADMIN_ADJUSTMENT is a manual balance change. Other identifiers name the awarded activity.")
            String eventType,
            @Schema(description = "Signed total point change as a decimal string.", pattern = DECIMAL, example = "0")
            String pointsRaw,
            @Schema(description = "Fixed points credited as a decimal string.", pattern = DECIMAL, example = "0")
            String fixedPointsRaw,
            @Schema(description = "Dynamic points credited as a decimal string.", pattern = DECIMAL, example = "0")
            String dynamicPointsRaw,
            @Schema(description = "Signed manual point adjustment as a decimal string.", pattern = DECIMAL, example = "0")
            String manualPointsRaw,
            @Schema(description = "Automatic awards can report a category breakdown and requested total. Manual adjustments "
                    + "report the administrator, reason and balances. Historical entries can contain an empty object.",
                    implementation = PointsLogDetails.class)
            Map<String, Object> details
    ) {
    }

    public record PointsLogPage(
            @Schema(description = "Ledger entries on this page.")
            List<PointsLogEntry> records,
            @Schema(description = "One-based page number.")
            long current,
            @Schema(description = "Maximum number of entries per page.")
            long size,
            @Schema(description = "Total matching ledger entries.")
            long total,
            @Schema(description = "Total number of available pages.")
            long pages
    ) {
    }

    private record PointsLogDetails(
            @Schema(description = "Categories credited for an automatic award.") List<PointsBreakdown> breakdown,
            @Schema(description = "Sum of requested points across all categories before caps.", minimum = "0") Long requestedTotal,
            @Schema(description = "Reason recorded by the administrator for a manual adjustment.") String reason,
            @Schema(description = "Sparkle user ID of the administrator who adjusted the balance.", minimum = "0") Long operatorId,
            @Schema(description = "Manual balance change. A negative value deducts points.") Long deltaPoints,
            @Schema(description = "Account balance before the manual adjustment.", minimum = "0") Long balanceBefore,
            @Schema(description = "Account balance after the manual adjustment.", minimum = "0") Long balanceAfter
    ) {
    }

    @Schema(requiredProperties = {"category", "component", "requestedPoints", "awardedPoints", "itemCount", "rawValue"})
    private record PointsBreakdown(
            @Schema(description = "Points category that earned the award.") PointCategory category,
            @Schema(description = "Whether the category is fixed or dynamic.") PointComponent component,
            @Schema(description = "Award requested before caps.", minimum = "0") long requestedPoints,
            @Schema(description = "Points credited after applying caps.", minimum = "0") long awardedPoints,
            @Schema(description = "Number of qualifying items counted in the category.", minimum = "0") long itemCount,
            @Schema(description = "Underlying quantity for the category, such as bytes for traffic awards.", minimum = "0") long rawValue
    ) {
    }
}
