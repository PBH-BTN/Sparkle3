package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class IpTagModels {
    private IpTagModels() {}

    public record IpTag(@Schema(description = "Public tag name") String name,
                        @Schema(description = "RGB hex color") String color,
                        @Schema(description = "Effective icon name", nullable = true) String icon,
                        @Schema(description = "Whether this tag only partially covers the queried CIDR network") boolean partial) {
        public IpTag(String name, String color) {
            this(name, color, null, false);
        }

        public IpTag(String name, String color, String icon) {
            this(name, color, icon, false);
        }
    }

    public record TagCategory(@Schema(description = "Category ID") long id,
                              @Schema(description = "Category name") String name,
                              @Schema(description = "Category icon name", nullable = true) String icon,
                              @Schema(description = "Number of tags in this category") long tagCount) {}

    public record TagCategoryEdit(@Schema(description = "Category name, up to 64 characters") String name,
                                  @Schema(description = "Optional icon name", nullable = true) String icon) {}

    public record TagInfo(@Schema(description = "Tag ID") long id,
                          @Schema(description = "Public tag name") String name,
                          @Schema(description = "RGB hex color") String color,
                          @Schema(description = "Edit version") long revision,
                          @Schema(description = "Whether the tag has subscription sources") boolean subscribed,
                          @Schema(description = "Distinct manual and subscribed networks") long ruleCount,
                          @Schema(description = "Latest successful update", nullable = true) java.time.OffsetDateTime updatedAt,
                          @Schema(description = "Category ID, null if uncategorized", nullable = true) Long categoryId,
                          @Schema(description = "Category name, null if uncategorized", nullable = true) String categoryName,
                          @Schema(description = "Tag-specific icon name", nullable = true) String icon,
                          @Schema(description = "Effective icon name (tag icon or category fallback)", nullable = true) String effectiveIcon) {}

    public record TagList(@Schema(description = "Tag metadata without members") List<TagInfo> records,
                          @Schema(description = "Number of tags") long total,
                          @Schema(description = "Tags on this page with a pending on-demand refresh") List<Long> refreshingIds) {}

    public record TagEdit(@Schema(description = "Public tag name, up to 64 characters") String name,
                          @Schema(description = "RGB hex color, e.g. #165DFF") String color,
                          @Schema(description = "IPv4/IPv6 addresses and CIDRs") List<String> networks,
                          @Schema(description = "Required when replacing an existing tag", nullable = true) Long revision,
                          @Schema(description = "New HTTP(S) sources, admin only") List<String> subscriptionUrls,
                          @Schema(description = "New ASN sources (e.g. AS13335 or 13335), admin only") List<String> subscriptionAsns,
                          @Schema(description = "Keep these existing sources. Omit to retain all.") List<Long> keepSubscriptions,
                          @Schema(description = "Optional category ID, null for uncategorized", nullable = true) Long categoryId,
                          @Schema(description = "Optional icon name", nullable = true) String icon) {
        public TagEdit(String name, String color, List<String> networks, Long revision,
                       List<String> subscriptionUrls, List<Long> keepSubscriptions) {
            this(name, color, networks, revision, subscriptionUrls, null, keepSubscriptions, null, null);
        }

        public TagEdit(String name, String color, List<String> networks, Long revision,
                       List<String> subscriptionUrls, List<String> subscriptionAsns, List<Long> keepSubscriptions) {
            this(name, color, networks, revision, subscriptionUrls, subscriptionAsns, keepSubscriptions, null, null);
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
                            @Schema(description = "Configured sources without private URL paths") List<Subscription> subscriptions,
                            @Schema(description = "Category ID, null if uncategorized", nullable = true) Long categoryId,
                            @Schema(description = "Tag-specific icon name", nullable = true) String icon) {}

    public record Members(@Schema(description = "Addresses and CIDRs to append") List<String> networks) {}

    public record BatchMove(@Schema(description = "Tag IDs to move") List<Long> ids,
                            @Schema(description = "Target category ID, null for uncategorized", nullable = true) Long categoryId) {}

    public record BatchDelete(@Schema(description = "Tag IDs to delete") List<Long> ids) {}

    public record TagSettings(@Schema(description = "Auto-approve user tag when N distinct users submit the same tag and IP; 0 disables auto-approval") int autoApproveThreshold,
                              @Schema(description = "User tag expiration in milliseconds; 0 means never expires") long userTagExpireMs) {}

    public record UserTagOption(@Schema(description = "Tag ID") long id,
                                @Schema(description = "Tag name") String name,
                                @Schema(description = "RGB hex color") String color,
                                @Schema(description = "Category ID, null if uncategorized", nullable = true) Long categoryId,
                                @Schema(description = "Category name, null if uncategorized", nullable = true) String categoryName,
                                @Schema(description = "Effective icon name", nullable = true) String effectiveIcon) {}

    public record UserTagSubmit(@Schema(description = "Existing approved tag ID", nullable = true) Long tagId,
                                @Schema(description = "New tag name when requesting a new tag", nullable = true) String newTagName,
                                @Schema(description = "RGB hex color for new tag", nullable = true) String newTagColor,
                                @Schema(description = "Category ID for new tag, null for uncategorized", nullable = true) Long categoryId,
                                @Schema(description = "Optional icon name for new tag", nullable = true) String icon,
                                @Schema(description = "IPv4/IPv6 addresses or CIDRs") List<String> networks) {}

    public record UserTagSubmitResult(@Schema(description = "Tag ID") long tagId,
                                      @Schema(description = "Whether the tag is already approved") boolean tagApproved,
                                      @Schema(description = "Number of submitted addresses") int submitted,
                                      @Schema(description = "Number of addresses auto-approved immediately") int autoApproved) {}

    public record UserTagSubmission(@Schema(description = "Submission ID") long id,
                                    @Schema(description = "Tag ID") long tagId,
                                    @Schema(description = "Tag name") String tagName,
                                    @Schema(description = "Tag color") String tagColor,
                                    @Schema(description = "Whether the tag itself is approved") boolean tagApproved,
                                    @Schema(description = "Category ID", nullable = true) Long categoryId,
                                    @Schema(description = "Category name", nullable = true) String categoryName,
                                    @Schema(description = "Effective icon name", nullable = true) String effectiveIcon,
                                    @Schema(description = "Target IP or CIDR") String subnet,
                                    @Schema(description = "Submitting user ID") long userId,
                                    @Schema(description = "Submitting username", nullable = true) String username,
                                    @Schema(description = "Submission status: PENDING, APPROVED, REJECTED") String status,
                                    @Schema(description = "Submission time") java.time.OffsetDateTime createdAt,
                                    @Schema(description = "Expiration time, null if permanent", nullable = true) java.time.OffsetDateTime expiresAt,
                                    @Schema(description = "Distinct users who submitted this tag for this IP") long supporterCount) {}

    public record UserTagSubmissionList(@Schema(description = "User tag submissions") List<UserTagSubmission> records,
                                        @Schema(description = "Total count") long total) {}

    public record SubmissionReview(@Schema(description = "Submission IDs to approve or reject") List<Long> ids) {}

    public record ReadOnlyTagProviderInfo(
            @Schema(description = "Unique provider identifier") String providerId,
            @Schema(description = "Owning plugin ID or built-in") String pluginId,
            @Schema(description = "Display category name configured in the plugin", nullable = true) String categoryName,
            @Schema(description = "Public read-only tag name") String name,
            @Schema(description = "RGB hex color") String color,
            @Schema(description = "Optional icon name", nullable = true) String icon,
            @Schema(description = "Whether this read-only tag provider is currently enabled") boolean enabled,
            @Schema(description = "Current number of active IP entries supplied by this provider") long entryCount,
            @Schema(description = "Last update timestamp of provider entries", nullable = true) java.time.OffsetDateTime updatedAt) {}
}
