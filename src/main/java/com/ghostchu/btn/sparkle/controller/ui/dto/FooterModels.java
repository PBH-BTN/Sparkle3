package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class FooterModels {
    private FooterModels() {
    }

    public enum FooterAudience {
        @Schema(description = "Any signed-in Sparkle user may see the content.")
        AUTHENTICATED,
        @Schema(description = "Sparkle moderators and administrators may see the content.")
        MODERATOR,
        @Schema(description = "Only Sparkle administrators may see the content.")
        ADMIN
    }

    public record FooterLinkView(
            @Schema(description = "Link or image label shown in the Chinese locale.")
            String labelZh,
            @Schema(description = "Link or image label shown in the English locale.")
            String labelEn,
            @Schema(description = "Destination URL opened when the visitor selects the item.")
            String href
    ) {
    }

    public enum FooterRightSidebarBlockType {
        @Schema(description = "A clickable badge image displayed on its own row.")
        BADGE,
        @Schema(description = "A horizontal row of compact clickable icon buttons.")
        ICON_ROW,
        @Schema(description = "A line of text, optionally linked to an internal path or external URL.")
        TEXT
    }

    public record FooterRightSidebarIconItem(
            @Schema(description = "Built-in icon key or 'custom' when providing an external/internal icon URL.")
            String icon,
            @Schema(description = "Image URL used when icon is blank or 'custom'.")
            String iconUrl,
            @Schema(description = "Accessible label or tooltip shown in the Chinese locale.")
            String labelZh,
            @Schema(description = "Accessible label or tooltip shown in the English locale.")
            String labelEn,
            @Schema(description = "Destination URL opened when the visitor activates the icon button.")
            String href
    ) {
    }

    public record FooterRightSidebarBlock(
            @Schema(description = "Type of right sidebar block.")
            FooterRightSidebarBlockType type,
            @Schema(description = "Built-in badge preset key or 'custom' (used by BADGE blocks).")
            String badgePreset,
            @Schema(description = "Badge image URL when badgePreset is blank or 'custom' (used by BADGE blocks).")
            String iconUrl,
            @Schema(description = "Text or accessible image description shown in the Chinese locale.")
            String labelZh,
            @Schema(description = "Text or accessible image description shown in the English locale.")
            String labelEn,
            @Schema(description = "Destination URL. Required for BADGE, optional for TEXT, ignored for ICON_ROW.")
            String href,
            @Schema(description = "Compact icon buttons in display order (used by ICON_ROW blocks, 1 to 16 items).")
            List<FooterRightSidebarIconItem> items
    ) {
    }

    public record FooterSupportButton(
            @Schema(description = "Link or image label shown in the Chinese locale.")
            String labelZh,
            @Schema(description = "Link or image label shown in the English locale.")
            String labelEn,
            @Schema(description = "Destination URL opened when the visitor selects the item.")
            String href,
            @Schema(description = "Source URL of the support button image.")
            String iconUrl
    ) {
    }

    public record FooterColumnView(
            @Schema(description = "Column heading shown in the Chinese locale.")
            String titleZh,
            @Schema(description = "Column heading shown in the English locale.")
            String titleEn,
            @Schema(description = "Links in the display order for this footer column.")
            List<FooterLinkView> links
    ) {
    }

    public record FooterMetricSetting(
            @Schema(description = "Identifier of the performance metric this setting controls.")
            String key,
            @Schema(description = "Whether Sparkle publishes this metric to the selected audience.")
            boolean enabled,
            @Schema(description = "Minimum audience allowed to see the metric.")
            FooterAudience audience
    ) {
    }

    public record FooterConfigView(
            @Schema(description = "Chinese footer disclaimer, up to 20000 characters.")
            String disclaimerZh,
            @Schema(description = "English footer disclaimer, up to 20000 characters.")
            String disclaimerEn,
            @Schema(description = "Minimum audience allowed to see the localized disclaimer.")
            FooterAudience disclaimerAudience,
            @Schema(description = "ICP filing registration number, up to 128 characters.")
            String icp,
            @Schema(description = "Minimum audience allowed to see the ICP filing number.")
            FooterAudience icpAudience,
            @Schema(description = "Up to 12 columns, each with at least one localized title and up to 30 links.")
            List<FooterColumnView> columns,
            @Schema(description = "Minimum audience allowed to see footer link columns.")
            FooterAudience columnsAudience,
            @Schema(description = "Minimum audience allowed to see the server clock.")
            FooterAudience timeAudience,
            @Schema(description = "Minimum audience allowed to see the visitor details.")
            FooterAudience loginAudience,
            @Schema(description = "Minimum audience allowed to see build information (Git branch, commit hash and build time).")
            FooterAudience buildInfoAudience,
            @Schema(description = "Visibility settings for individual performance metrics.")
            List<FooterMetricSetting> performanceMetrics,
            @Schema(description = "Up to 12 support buttons in display order. Each requires at least one localized image description and valid link and image URLs.")
            List<FooterSupportButton> supportButtons,
            @Schema(description = "Up to 20 composable right sidebar blocks in vertical display order (BADGE, ICON_ROW, TEXT).")
            List<FooterRightSidebarBlock> rightSidebarBlocks
    ) {
    }

    public record FooterPerformanceView(
            @Schema(description = "Host load average over one minute.")
            Double loadAverage1,
            @Schema(description = "Host load average over five minutes.")
            Double loadAverage5,
            @Schema(description = "Host load average over fifteen minutes.")
            Double loadAverage15,
            @Schema(description = "Host CPU usage as a percentage.")
            Double cpuPercent,
            @Schema(description = "Host memory usage as a percentage.")
            Double memoryPercent,
            @Schema(description = "Elapsed seconds since the host booted.")
            Long systemUptimeSeconds,
            @Schema(description = "Elapsed seconds since the Sparkle process started.")
            Long serverUptimeSeconds,
            @Schema(description = "Disk read throughput in bytes per second.")
            Double diskIoReadBytesPerSecond,
            @Schema(description = "Disk write throughput in bytes per second.")
            Double diskIoWriteBytesPerSecond,
            @Schema(description = "Inbound network throughput in bytes per second.")
            Double networkReceiveBytesPerSecond,
            @Schema(description = "Outbound network throughput in bytes per second.")
            Double networkTransmitBytesPerSecond,
            @Schema(description = "Observed HTTP requests per second.")
            Double httpRequestsPerSecond,
            @Schema(description = "Observed SQL queries per second.")
            Double sqlQueriesPerSecond,
            @Schema(description = "Observed Redis commands per second.")
            Double redisQueriesPerSecond,
            @Schema(description = "Response latency grouped by API, BTN protocol and other traffic.")
            HttpResponsePerformanceView httpResponses
    ) {
    }

    public record HttpResponsePerformanceView(
            @Schema(description = "Mean response latency for API requests in milliseconds.")
            Double apiAverageMillis,
            @Schema(description = "99th-percentile response latency for API requests in milliseconds.")
            Double apiP99Millis,
            @Schema(description = "Mean response latency for BTN protocol requests in milliseconds.")
            Double btnPingAverageMillis,
            @Schema(description = "99th-percentile response latency for BTN protocol requests in milliseconds.")
            Double btnPingP99Millis,
            @Schema(description = "Mean response latency for other HTTP requests in milliseconds.")
            Double otherAverageMillis,
            @Schema(description = "99th-percentile response latency for other HTTP requests in milliseconds.")
            Double otherP99Millis
    ) {
    }

    public record WorldTimeView(
            @Schema(description = "Server clock as milliseconds since the Unix epoch.")
            long serverEpochMillis,
            @Schema(description = "Identifier of the server time zone.")
            String serverTimeZone
    ) {
    }

    public enum ProxyProvider {
        @Schema(description = "The request arrived through Cloudflare.")
        CLOUDFLARE,
        @Schema(description = "The request arrived through Tencent EdgeOne.")
        TENCENT_EDGEONE,
        @Schema(description = "The request arrived without a recognized proxy.")
        DIRECT,
        @Schema(description = "The request arrived through a generic relay.")
        RELAY
    }

    public record VisitorView(
            @Schema(description = "Client address observed by Sparkle.")
            String ip,
            @Schema(description = "Human-readable geographic label for the client address, if available.")
            String geo,
            @Schema(description = "Operating system recognized from the request user agent.")
            String system,
            @Schema(description = "Browser recognized from the request user agent.")
            String browser,
            @Schema(description = "Proxy service detected for the request, or DIRECT for a direct connection.")
            ProxyProvider proxyProvider
    ) {
    }

    public record FooterBuildInfoView(
            @Schema(description = "Git branch name recorded when Sparkle was built.")
            String branch,
            @Schema(description = "Full Git commit hash recorded when Sparkle was built.")
            String commit,
            @Schema(description = "Abbreviated Git commit hash recorded when Sparkle was built.")
            String commitShort,
            @Schema(description = "Build timestamp in ISO-8601 UTC format.")
            OffsetDateTime builtAt
    ) {
    }

    public record FooterResponse(
            @Schema(description = "Chinese disclaimer visible to this visitor.")
            String disclaimerZh,
            @Schema(description = "English disclaimer visible to this visitor.")
            String disclaimerEn,
            @Schema(description = "ICP filing number visible to this visitor.")
            String icp,
            @Schema(description = "Footer link columns visible to this visitor.")
            List<FooterColumnView> columns,
            @Schema(description = "Server clock and time zone when permitted by footer visibility settings.")
            WorldTimeView worldTime,
            @Schema(description = "Metrics available to the visitor. Individual values are null when unavailable or hidden.")
            FooterPerformanceView performance,
            @Schema(description = "Details inferred from the current request when permitted by footer visibility settings.")
            VisitorView visitor,
            @Schema(description = "Build metadata (Git branch, commit hash and build time) when permitted by footer visibility settings.")
            FooterBuildInfoView buildInfo,
            @Schema(description = "Support buttons to render in display order.")
            List<FooterSupportButton> supportButtons,
            @Schema(description = "Composable right sidebar blocks to render in vertical display order.")
            List<FooterRightSidebarBlock> rightSidebarBlocks
    ) {
    }
}
