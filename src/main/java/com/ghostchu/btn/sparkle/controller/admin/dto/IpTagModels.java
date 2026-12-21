package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class IpTagModels {
    private IpTagModels() {}

    public record IpTag(@Schema(description = "Public tag name") String name,
                        @Schema(description = "RGB hex color") String color) {}

    public record TagInfo(@Schema(description = "Tag ID") long id,
                          @Schema(description = "Public tag name") String name,
                          @Schema(description = "RGB hex color") String color,
                          @Schema(description = "Edit version") long revision,
                          @Schema(description = "Whether the tag has subscription sources") boolean subscribed,
                          @Schema(description = "Distinct manual and subscribed networks") long ruleCount,
                          @Schema(description = "Latest successful update", nullable = true) java.time.OffsetDateTime updatedAt) {}

    public record TagList(@Schema(description = "Tag metadata without members") List<TagInfo> records,
                          @Schema(description = "Number of tags") long total,
                          @Schema(description = "Tags on this page with a pending on-demand refresh") List<Long> refreshingIds) {}

    public record TagEdit(@Schema(description = "Public tag name, up to 64 characters") String name,
                          @Schema(description = "RGB hex color, e.g. #165DFF") String color,
                          @Schema(description = "IPv4/IPv6 addresses and CIDRs") List<String> networks,
                          @Schema(description = "Required when replacing an existing tag", nullable = true) Long revision,
                          @Schema(description = "New HTTP(S) sources, admin only") List<String> subscriptionUrls,
                          @Schema(description = "New ASN sources (e.g. AS13335 or 13335), admin only") List<String> subscriptionAsns,
                          @Schema(description = "Keep these existing sources. Omit to retain all.") List<Long> keepSubscriptions) {
        public TagEdit(String name, String color, List<String> networks, Long revision,
                       List<String> subscriptionUrls, List<Long> keepSubscriptions) {
            this(name, color, networks, revision, subscriptionUrls, null, keepSubscriptions);
        }
    }

    public record Subscription(@Schema(description = "Source ID") long id,
                               @Schema(description = "Source hostname or ASN") String host,
                               @Schema(description = "Number of imported networks") long count,
                               @Schema(description = "Source type: url or asn") String type) {}

    public record TagDetail(@Schema(description = "Public tag name") String name,
                            @Schema(description = "RGB hex color") String color,
                            @Schema(description = "Manual addresses and CIDRs") List<String> networks,
                            @Schema(description = "Edit version") long revision,
                            @Schema(description = "Configured sources without private URL paths") List<Subscription> subscriptions) {}

    public record Members(@Schema(description = "Addresses and CIDRs to append") List<String> networks) {}
}
