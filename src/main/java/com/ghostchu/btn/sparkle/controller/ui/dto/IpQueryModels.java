package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class IpQueryModels {
    private IpQueryModels() {
    }

    public record LookupResponse(
            @Schema(description = "Original search value with surrounding whitespace removed.")
            String input,
            @Schema(description = "Canonical form of the input address without its CIDR prefix.")
            String normalizedAddress,
            @Schema(description = "Canonical network and prefix for the queried range.")
            String canonicalCidr,
            @Schema(description = "First address in the queried range.")
            String networkAddress,
            @Schema(description = "Inclusive lower address of the queried range.")
            String rangeStart,
            @Schema(description = "Inclusive upper address of the queried range.")
            String rangeEnd,
            @Schema(description = "IP protocol version.",
                    oneOf = {Ipv4Version.class, Ipv6Version.class})
            int ipVersion,
            @Schema(description = "Prefix length of the queried network, or full address width for a host query.")
            int prefixLength,
            @Schema(description = "Number of addresses in the range, as a decimal string.",
                    pattern = "^[1-9][0-9]*$", example = "256")
            String totalAddresses,
            @Schema(description = "Expanded representation of the supplied address.")
            String expandedAddress,
            @Schema(description = "Binary representation of the supplied address.")
            String binaryAddress,
            @Schema(description = "Unsigned decimal representation of the IPv4 address. Null for IPv6.",
                    nullable = true, pattern = "^[0-9]+$", example = "3221226026")
            String decimalAddress,
            @Schema(description = "Reverse DNS lookup name derived from the address for a PTR lookup.")
            String reverseDnsName,
            @Schema(description = "Address classification flags such as PUBLIC, PRIVATE, CGNAT and DOCUMENTATION.")
            List<String> flags,
            @Schema(description = "Whether the address classification permits global routing.")
            boolean globallyRoutable,
            @Schema(description = "Canonical CIDR selected for comments by default.")
            String defaultCommentScope,
            @Schema(description = "Default comment prefix length. Uses the supplied prefix if supported, otherwise /24 for IPv4 or /56 for IPv6.")
            int defaultCommentPrefix,
            @Schema(description = "Approved comments in the default scope. Zero when comments are hidden.")
            long commentsCount,
            @Schema(description = "Supported prefixes and corresponding canonical scopes for reading and posting comments.")
            List<CommentScopeOption> commentScopes,
            @Schema(description = "Geolocation of the first address. Null when unavailable.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            GeoView geoStart,
            @Schema(description = "Geolocation of the last address. Null when unavailable.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            GeoView geoEnd,
            @Schema(description = "BTN observations and labels for addresses in the range.")
            IpQueryResult activity,
            @Schema(description = "Comment visibility, publishing and moderation settings.")
            CommentAccess commentAccess,
            @Schema(description = "Date and time the response was assembled.")
            OffsetDateTime generatedAt,
            @Schema(description = "AbuseIPDB check result for browser lookups when configured. Null when disabled or omitted for client protocol queries.",
                    nullable = true, types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            AbuseIpDbView abuseIpDb
    ) {
        public LookupResponse(
                String input,
                String normalizedAddress,
                String canonicalCidr,
                String networkAddress,
                String rangeStart,
                String rangeEnd,
                int ipVersion,
                int prefixLength,
                String totalAddresses,
                String expandedAddress,
                String binaryAddress,
                String decimalAddress,
                String reverseDnsName,
                List<String> flags,
                boolean globallyRoutable,
                String defaultCommentScope,
                int defaultCommentPrefix,
                long commentsCount,
                List<CommentScopeOption> commentScopes,
                GeoView geoStart,
                GeoView geoEnd,
                IpQueryResult activity,
                CommentAccess commentAccess,
                OffsetDateTime generatedAt
        ) {
            this(input, normalizedAddress, canonicalCidr, networkAddress, rangeStart, rangeEnd, ipVersion,
                    prefixLength, totalAddresses, expandedAddress, binaryAddress, decimalAddress, reverseDnsName,
                    flags, globallyRoutable, defaultCommentScope, defaultCommentPrefix, commentsCount, commentScopes,
                    geoStart, geoEnd, activity, commentAccess, generatedAt, null);
        }
    }

    public record AbuseIpDbReportView(
            @Schema(description = "Timestamp when the report was submitted to AbuseIPDB.", nullable = true)
            OffsetDateTime reportedAt,
            @Schema(description = "Official AbuseIPDB category IDs associated with this report.")
            List<Integer> categories,
            @Schema(description = "Reporter comment text.", nullable = true)
            String comment,
            @Schema(description = "ISO 3166-1 alpha-2 country code of the reporter.", nullable = true)
            String reporterCountryCode,
            @Schema(description = "Display country name of the reporter.", nullable = true)
            String reporterCountryName
    ) {
        public AbuseIpDbReportView {
            categories = categories == null ? List.of() : List.copyOf(categories);
        }
    }

    public record AbuseIpDbView(
            @Schema(description = "Lookup state: AVAILABLE, SKIPPED_CIDR, SKIPPED_NON_PUBLIC, RATE_LIMITED, or UNAVAILABLE.")
            String status,
            @Schema(description = "Normalized IP address evaluated against AbuseIPDB.", nullable = true)
            String ipAddress,
            @Schema(description = "AbuseIPDB confidence score from 0 to 100.", nullable = true)
            Integer abuseConfidenceScore,
            @Schema(description = "Total reports within maxAgeInDays.", nullable = true)
            Integer totalReports,
            @Schema(description = "Number of distinct reporters within maxAgeInDays.", nullable = true)
            Integer numDistinctUsers,
            @Schema(description = "Most recent report timestamp.", nullable = true)
            OffsetDateTime lastReportedAt,
            @Schema(description = "Reported network usage type.", nullable = true)
            String usageType,
            @Schema(description = "ISP name reported by AbuseIPDB.", nullable = true)
            String isp,
            @Schema(description = "Primary domain associated with the IP.", nullable = true)
            String domain,
            @Schema(description = "Observed hostnames associated with the IP.")
            List<String> hostnames,
            @Schema(description = "ISO 3166-1 alpha-2 country code from AbuseIPDB.", nullable = true)
            String countryCode,
            @Schema(description = "Whether AbuseIPDB marks the IP as whitelisted.", nullable = true)
            Boolean isWhitelisted,
            @Schema(description = "Whether AbuseIPDB identifies the IP as a Tor exit node.", nullable = true)
            Boolean isTor,
            @Schema(description = "Lookback window in days used for the query.")
            int maxAgeInDays,
            @Schema(description = "Whether this result was served from Redis cache.")
            boolean cached,
            @Schema(description = "Timestamp when this view was fetched or evaluated.")
            OffsetDateTime fetchedAt,
            @Schema(description = "Recent report records returned by AbuseIPDB within maxAgeInDays.")
            List<AbuseIpDbReportView> reports
    ) {
        public AbuseIpDbView {
            hostnames = hostnames == null ? List.of() : List.copyOf(hostnames);
            reports = reports == null ? List.of() : List.copyOf(reports);
        }

        public AbuseIpDbView withCached(boolean value) {
            return new AbuseIpDbView(status, ipAddress, abuseConfidenceScore, totalReports, numDistinctUsers,
                    lastReportedAt, usageType, isp, domain, hostnames, countryCode, isWhitelisted, isTor,
                    maxAgeInDays, value, fetchedAt, reports);
        }
    }

    @Schema(type = "integer", _const = "4", description = "IPv4 address.")
    private static final class Ipv4Version { }

    @Schema(type = "integer", _const = "6", description = "IPv6 address.")
    private static final class Ipv6Version { }

    public record GeoView(
            @Schema(description = "Name of the country associated with the address.",
                    nullable = true)
            String country,
            @Schema(description = "ISO 3166-1 alpha-2 country code.",
                    nullable = true)
            String countryIso,
            @Schema(description = "Province or region from the geolocation database.",
                    nullable = true)
            String province,
            @Schema(description = "City name from the geolocation database.",
                    nullable = true)
            String city,
            @Schema(description = "District name when supplied by the geolocation database.",
                    nullable = true)
            String district,
            @Schema(description = "Autonomous system number prefixed with AS.",
                    nullable = true)
            String asn,
            @Schema(description = "Organization associated with the autonomous system.",
                    nullable = true)
            String asnOrganization,
            @Schema(description = "Network address or CIDR reported for the autonomous system.",
                    nullable = true)
            String asnNetwork,
            @Schema(description = "Internet service provider name.",
                    nullable = true)
            String isp,
            @Schema(description = "Connection or network classification from the geolocation database.",
                    nullable = true)
            String networkType
    ) {
    }

    public record CommentAccess(
            @Schema(description = "Whether this instance displays IP comments.")
            boolean visible,
            @Schema(description = "Whether this instance accepts new comments and edits.")
            boolean publishingEnabled,
            @Schema(description = "Whether submissions are queued for content moderation.")
            boolean moderationEnabled,
            @Schema(description = "Maximum accepted length of normalized comment text.")
            int maxLength,
            @Schema(description = "Maximum non-deleted comments a caller can submit per rolling hour.")
            int hourlyLimit
    ) {
    }

    public record CommentScopeOption(
            @Schema(description = "Supported prefix length for this comment scope.")
            int prefix,
            @Schema(description = "Canonical CIDR of this comment scope.")
            String scope,
            @Schema(description = "Whether this is the default comment scope.")
            boolean selected
    ) {
    }

    public record CommentPage(
            @Schema(description = "Comment records on this page.")
            List<CommentView> records,
            @Schema(description = "One-based page number.")
            long current,
            @Schema(description = "Effective maximum page size.")
            long size,
            @Schema(description = "Total matching comments.")
            long total,
            @Schema(description = "Total number of pages.")
            long pages,
            @Schema(description = "Canonical CIDR used for the comment query.")
            String scope,
            @Schema(description = "Effective visibility, publishing and moderation settings.")
            CommentAccess access,
            @Schema(description = "Visible quotes of approved, non-deleted parent comments, keyed by decimal-string comment ID. May include parents from other pages. Omitted when no quotes are available.")
            @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<Long, CommentQuote> replyQuotes
    ) {
        public CommentPage(List<CommentView> records, long current, long size, long total, long pages,
                           String scope, CommentAccess access) {
            this(records, current, size, total, pages, scope, access, Map.of());
        }
    }

    public record CommentQuote(
            @Schema(description = "Visible display name of the quoted author.", nullable = true)
            String authorNickname,
            @Schema(description = "Whether moderation hides the display name of the quoted author.")
            boolean authorModerationHidden,
            @Schema(description = "Excerpt of the quoted parent comment.")
            String excerpt,
            @Schema(description = "Original timestamp of the quoted parent comment.")
            OffsetDateTime createdAt
    ) {
    }

    public record CommentView(
            @Schema(description = "Comment ID.")
            long id,
            @Schema(description = "Parent comment ID. Null for a top-level comment.", nullable = true)
            Long parentId,
            @Schema(description = "Canonical CIDR of the comment scope.")
            String network,
            @Schema(description = "Sparkle account ID as a decimal string. Null when the author account is detached.", nullable = true)
            String authorId,
            @Schema(description = "Display name after privacy and moderation checks. Null when hidden.", nullable = true)
            String authorNickname,
            @Schema(description = "Visible avatar URL. Null when unavailable or hidden.", nullable = true)
            String authorAvatarUrl,
            @Schema(description = "Whether the author is displayed anonymously.")
            boolean authorAnonymous,
            @Schema(description = "Whether moderation hides the author display name.")
            boolean authorModerationHidden,
            @Schema(description = "Plain-text comment content.")
            String content,
            @Schema(description = "Current edit revision, starting at 1.")
            int revision,
            @Schema(description = "Whether a later revision exists.")
            boolean edited,
            @Schema(description = "Current moderation state of the comment.")
            String moderationStatus,
            @Schema(description = "Reason for the moderation decision when visible to the caller.", nullable = true)
            String moderationReason,
            @Schema(description = "Author source address when requester privileges permit viewing it.", nullable = true)
            String authorIp,
            @Schema(description = "Author user agent when requester privileges permit viewing it.", nullable = true)
            String authorUserAgent,
            @Schema(description = "Time this comment was first submitted.")
            OffsetDateTime createdAt,
            @Schema(description = "Time this comment was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Whether this comment belongs to the caller.")
            boolean self,
            @Schema(description = "Whether the caller can edit this comment.")
            boolean canEdit,
            @Schema(description = "Whether the caller can delete this comment.")
            boolean canDelete,
            @Schema(description = "Visible historical revisions in revision order.")
            List<CommentRevisionView> history
    ) {
        public CommentView withAuthorAvatarUrl(String avatarUrl) {
            return new CommentView(id, parentId, network, authorId, authorNickname, avatarUrl, authorAnonymous,
                    authorModerationHidden, content, revision, edited, moderationStatus, moderationReason, authorIp,
                    authorUserAgent, createdAt, updatedAt, self, canEdit, canDelete, history);
        }
    }

    public record CommentRevisionView(
            @Schema(description = "Edit revision number.")
            int revision,
            @Schema(description = "Plain-text content for this revision.")
            String content,
            @Schema(description = "Moderation state for this revision.")
            String moderationStatus,
            @Schema(description = "Reason for the moderation decision when visible to the caller.", nullable = true)
            String moderationReason,
            @Schema(description = "Source address used to submit this revision when caller privileges permit viewing it.", nullable = true)
            String editorIp,
            @Schema(description = "User agent used to submit this revision when caller privileges permit viewing it.", nullable = true)
            String editorUserAgent,
            @Schema(description = "Time this revision was submitted.")
            OffsetDateTime createdAt
    ) {
    }

    public record CreateCommentRequest(
            @Schema(description = "Address or CIDR that identifies a comment scope. The server normalizes it to a supported network prefix.",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "192.0.2.11")
            String scope,
            @Schema(description = "Optional approved parent comment ID. Replies use their parent's network.", nullable = true)
            Long parentId,
            @Schema(description = "Plain-text comment, subject to the limits in commentAccess.", requiredMode = Schema.RequiredMode.REQUIRED)
            String content
    ) {
    }

    public record UpdateCommentRequest(
            @Schema(description = "Replacement plain-text content, subject to the limits in commentAccess.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String content,
            @Schema(description = "Revision returned by the comment API. When supplied it must match the current revision.",
                    nullable = true, minimum = "1")
            Integer revision
    ) {
    }
}
