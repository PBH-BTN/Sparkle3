package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.constants.PointComponent;
import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.BasicInfo;
import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.PointsRanking;
import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.Rankings;
import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.Traffic7d;
import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.UserDataResponse;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryResponseDto;
import com.ghostchu.btn.sparkle.controller.ui.dto.HomepageIpFlagModels.DailyIpFlags;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentScopeOption;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.LookupResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.PointsModels.PointsLogEntry;
import com.ghostchu.btn.sparkle.controller.ui.dto.SubmissionModels.SubmissionRecord;
import com.ghostchu.btn.sparkle.controller.ui.dto.TrafficStatisticsModels.DailyTraffic;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.HomeStats;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.SessionResponse;
import com.ghostchu.btn.sparkle.service.IpQueryLabelService.Label;
import com.ghostchu.btn.sparkle.service.UserCareerService.CareerView;
import com.ghostchu.btn.sparkle.service.dto.BanHistoryDto;
import com.ghostchu.btn.sparkle.service.dto.SwarmTrackerDto;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult.IpQueryResultBans;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult.IpQueryResultSwarms;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult.IpQueryTorrents;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl.IpQueryResult.IpQueryTraffic;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class OpenApiWireModels {
    private static final String DECIMAL_INTEGER = "^-?[0-9]+$";
    private static final String UNSIGNED_DECIMAL = "^[0-9]+(?:\\.[0-9]+)?$";

    private OpenApiWireModels() {
    }

    static void customize(OpenAPI document) {
        Map<String, Schema> schemas = document.getComponents().getSchemas();
        documentPeerAddresses(schemas);
        documentIpLookup(schemas);
        documentFlarumData(schemas);
        documentPointLedger(schemas);
        documentHomeStatistics(schemas);
        documentTrafficMetrics(schemas);
        documentCareer(schemas, document);
        documentOptionalSections(schemas);
    }

    private static void documentPeerAddresses(Map<String, Schema> schemas) {
        for (Class<?> type : List.of(BanHistoryDto.class, SwarmTrackerDto.class)) {
            field(schemas, type, "peer_ip", ipAddress());
        }
        for (Class<?> type : List.of(BanHistoryResponseDto.class, SubmissionRecord.class)) {
            field(schemas, type, "peerIp", ipAddress());
        }
        field(schemas, BanHistoryDto.class, "structured_data", banMetadata());
        field(schemas, BanHistoryResponseDto.class, "structuredData", banMetadata());
        field(schemas, SubmissionRecord.class, "structuredData", banMetadata().description(
                "Client-supplied JSON metadata for a ban. Null for other submission types or when no metadata is available. "
                        + "Keys and values are defined by the reporting client and its rule module."));
    }

    private static void documentIpLookup(Map<String, Schema> schemas) {
        var labelType = new StringSchema();
        labelType.setEnum(List.of("ip_denylist", "ip_allowlist", "btn_user", "btn_bypass"));
        field(schemas, Label.class, "type", labelType.description("Kind of matching rule or BTN membership label."));
        field(schemas, Label.class, "source", nullable(new StringSchema()).description(
                "Rule source key, such as manual, overdownload or btn-bypass, or null when the label has no rule source."));
        field(schemas, Label.class, "name", nullable(new StringSchema()).description(
                "Rule category or publicly visible BTN account nickname. Null when unnamed or when a nickname is hidden."));

        descriptions(schemas, LookupResponse.class, Map.ofEntries(
                Map.entry("input", "Original search value with surrounding whitespace removed."),
                Map.entry("normalizedAddress", "Canonical form of the supplied address without a CIDR prefix."),
                Map.entry("canonicalCidr", "Canonical network and prefix for the queried range."),
                Map.entry("networkAddress", "First IP address in the queried range."),
                Map.entry("rangeStart", "Inclusive lower address of the queried range."),
                Map.entry("rangeEnd", "Inclusive upper address of the queried range."),
                Map.entry("prefixLength", "Prefix length of the queried network, or full address width for a host query."),
                Map.entry("expandedAddress", "Expanded representation of the input address."),
                Map.entry("binaryAddress", "Binary representation of the input address."),
                Map.entry("reverseDnsName", "Reverse DNS lookup name derived from the address for a PTR lookup."),
                Map.entry("flags", "Address classification flags such as PUBLIC, PRIVATE, CGNAT and DOCUMENTATION."),
                Map.entry("globallyRoutable", "Whether the address classification permits global routing."),
                Map.entry("defaultCommentScope", "Canonical CIDR selected for comments by default."),
                Map.entry("defaultCommentPrefix", "Default comment prefix length. Uses the supplied prefix if supported, otherwise /24 for IPv4 or /56 for IPv6."),
                Map.entry("commentsCount", "Number of approved comments in the default scope. Zero when comments are hidden."),
                Map.entry("commentScopes", "Supported prefixes and canonical scopes available for viewing or posting comments."),
                Map.entry("activity", "BTN observations and labels for addresses in the queried range."),
                Map.entry("commentAccess", "Comment visibility, publishing and moderation settings."),
                Map.entry("generatedAt", "Date and time the response was assembled.")));
        field(schemas, LookupResponse.class, "totalAddresses", new StringSchema().pattern("^[1-9][0-9]*$").example("256")
                .description("Number of addresses in the queried range as a decimal string."));
        field(schemas, LookupResponse.class, "decimalAddress", nullable(new StringSchema().pattern("^[0-9]+$").example("3221226026"))
                .description("Unsigned decimal representation of the IPv4 address. Null for IPv6."));
        var ipVersion = new IntegerSchema();
        ipVersion.setEnum(List.of(4, 6));
        field(schemas, LookupResponse.class, "ipVersion", ipVersion.description("IP protocol version."));
        nullableField(schemas, LookupResponse.class, "geoStart", "Geolocation of the first address, or null when unavailable.");
        nullableField(schemas, LookupResponse.class, "geoEnd", "Geolocation of the last address, or null when unavailable.");
        descriptions(schemas, CommentScopeOption.class, Map.of(
                "prefix", "Supported prefix length for this comment scope.",
                "scope", "Canonical CIDR of this comment scope.",
                "selected", "Whether the option is the default comment scope."));
        descriptions(schemas, IpQueryResult.class, Map.of(
                "color", "Hexadecimal color string used by older clients when displaying this result.",
                "labels", "Display labels retained for older clients.",
                "label_details", "Structured labels for matching IP rules and BTN association."));
        descriptions(schemas, IpQueryResultBans.class, Map.of(
                "duration", "Historical query window in milliseconds for ban observations.",
                "total", "Number of matching ban observations in the window, before truncating the records list.",
                "records", "Up to 1,000 matching ban observations."));
        descriptions(schemas, IpQueryResultSwarms.class, Map.of(
                "duration", "Configured swarm reporting interval in milliseconds.",
                "total", "Number of matching swarm observations in the server's historical query window.",
                "records", "Up to 1,000 matching swarm observations.",
                "concurrent_download_torrents_count", "Distinct torrents the peers were downloading in the recent swarm reporting window.",
                "concurrent_seeding_torrents_count", "Distinct torrents the peers were seeding in the recent swarm reporting window."));
        descriptions(schemas, IpQueryTraffic.class, Map.of(
                "duration", "Historical measurement window in milliseconds.",
                "to_peer_traffic", "Bytes sent to matching peers across ban and swarm records.",
                "from_peer_traffic", "Bytes received from matching peers across ban and swarm records.",
                "share_ratio", "Received bytes divided by sent bytes. Zero when no bytes were received. "
                        + "999999999 when bytes were received and none were sent."));
        descriptions(schemas, IpQueryTorrents.class, Map.of(
                "duration", "Historical query window in milliseconds for banned torrents.",
                "count", "Distinct torrents with matching bans in that window."));
        descriptions(schemas, BanHistoryDto.class, Map.of(
                "populate_time", "Ban observation time in Unix epoch milliseconds.",
                "torrent", "Sparkle torrent identifier encoded as a decimal string."));
        descriptions(schemas, SwarmTrackerDto.class, Map.of(
                "first_time_seen", "First observation time in Unix epoch milliseconds.",
                "last_time_seen", "Most recent observation time in Unix epoch milliseconds.",
                "torrent", "Sparkle torrent identifier encoded as a decimal string."));
    }

    private static Schema<?> ipAddress() {
        return nullable(new StringSchema().example("192.0.2.42"))
                .description("IPv4 or IPv6 address in textual form, or null when unavailable.");
    }

    private static void documentFlarumData(Map<String, Schema> schemas) {
        descriptions(schemas, UserDataResponse.class, Map.of(
                "bound", "Whether the GitHub user ID is linked to a Sparkle account.",
                "githubUid", "GitHub user ID as a decimal string.",
                "generatedAt", "Date and time the integration response was assembled."));
        nullableField(schemas, UserDataResponse.class, "btnUserId", "Linked Sparkle user ID as a decimal string. Null when unbound.");
        nullableField(schemas, UserDataResponse.class, "basicInfo", "Public profile fields. Null when unbound.");
        nullableField(schemas, UserDataResponse.class, "traffic7d", "Traffic statistics for the configured interval. Null when unbound.");
        nullableField(schemas, UserDataResponse.class, "points", "Public point balance. Null when unbound or hidden by privacy settings.");
        nullableField(schemas, UserDataResponse.class, "rankings", "Public traffic and point rankings. Null when unbound.");
        nullableField(schemas, UserDataResponse.class, "privacy", "Visibility settings the integration must respect. Null when unbound.");
        nullableField(schemas, BasicInfo.class, "nickname", "Display name after privacy and moderation rules. Null when hidden.");
        nullableField(schemas, Traffic7d.class, "lastUpdatedAt", "Time of the last statistics refresh. Null when no refresh is available.");
        nullableField(schemas, Rankings.class, "traffic", "Traffic ranking. Null when statistics are disabled or unavailable.");
        nullableField(schemas, Rankings.class, "points", "Points ranking. Null when the user's point balance is hidden.");
        nullableField(schemas, PointsRanking.class, "rank", "One-based ranking by points. Null for system accounts excluded from rankings.");
    }

    private static Schema<?> banMetadata() {
        return nullable(new ObjectSchema().additionalProperties(true))
                .description("Client-supplied JSON object associated with the ban. Keys and arbitrary JSON values are defined "
                        + "by the reporting client and its rule module. An empty object or null can be returned.");
    }

    private static void documentPointLedger(Map<String, Schema> schemas) {
        var breakdown = new ObjectSchema()
                .addProperty("category", enumValues(PointCategory.values()).description("Points category that earned the award."))
                .addProperty("component", enumValues(PointComponent.values()).description("Whether the category is fixed or dynamic."))
                .addProperty("requestedPoints", count("Award requested for this category before applying caps."))
                .addProperty("awardedPoints", count("Points credited in this category after applying caps."))
                .addProperty("itemCount", count("Number of qualifying items counted by this category."))
                .addProperty("rawValue", count("Underlying measurement consumed by the category, such as bytes for traffic awards."))
                .required(List.of("category", "component", "requestedPoints", "awardedPoints", "itemCount", "rawValue"));
        var details = new ObjectSchema()
                .description("Ledger-event details. Automatic awards may include a category breakdown and requested total. "
                        + "Manual adjustments include the administrator, reason and balances. Historical entries may use an empty object.")
                .addProperty("breakdown", new ArraySchema().items(breakdown).description("Categories credited for an automatic award."))
                .addProperty("requestedTotal", count("Sum of requested points across all categories before caps."))
                .addProperty("reason", new StringSchema().description("Reason recorded by the administrator for a manual adjustment."))
                .addProperty("operatorId", count("Sparkle user ID of the administrator who adjusted the balance."))
                .addProperty("deltaPoints", int64("Manual change to the account balance. A negative value deducts points."))
                .addProperty("balanceBefore", count("Account balance before the manual adjustment."))
                .addProperty("balanceAfter", count("Account balance after the manual adjustment."));
        field(schemas, PointsLogEntry.class, "details", details);
        field(schemas, PointsLogEntry.class, "eventType", new StringSchema().description(
                "Ledger event identifier. ADMIN_ADJUSTMENT denotes a manual balance change. Other identifiers describe "
                        + "the operation that qualified for an automatic points award."));
        field(schemas, PointsLogEntry.class, "pointsRaw", decimal("Signed total point change as a decimal string."));
        field(schemas, PointsLogEntry.class, "fixedPointsRaw", decimal("Fixed points credited, as a decimal string."));
        field(schemas, PointsLogEntry.class, "dynamicPointsRaw", decimal("Dynamic points credited, as a decimal string."));
        field(schemas, PointsLogEntry.class, "manualPointsRaw", decimal("Signed manual point adjustment as a decimal string."));
    }

    private static void documentHomeStatistics(Map<String, Schema> schemas) {
        field(schemas, HomeStats.class, "banHistory", timeWindows("Ban records"));
        field(schemas, HomeStats.class, "userApps", timeWindows("Active BTN applications"));
        field(schemas, HomeStats.class, "swarmTracker", timeWindows("Swarm observations"));
        var modules = new ObjectSchema().description("Homepage visibility or availability by module ID.")
                .additionalProperties(new BooleanSchema());
        modules.addProperty("ban-history", flag("Ban-history counts are displayed."))
                .addProperty("active-apps", flag("Active application counts are displayed."))
                .addProperty("swarm-tracker", flag("Swarm observation counts are displayed."))
                .addProperty("torrents", flag("Torrent counts are displayed."))
                .addProperty("network-charts", flag("Network statistics charts are available."))
                .addProperty("companion-charts", flag("Companion client statistics charts are available."))
                .addProperty("ip-flags", flag("IP observation flag statistics are available."))
                .addProperty("network-traffic", flag("At least one traffic metric group is visible to this account."))
                .addProperty("network-reported", flag("Reported upload and download metrics are visible to this account."))
                .addProperty("network-confirmed", flag("Confirmed upload and download metrics are visible to this account."))
                .addProperty("network-activity", flag("Network activity duration metrics are visible to this account."))
                .addProperty("network-average-loss", flag("Average traffic loss is visible to this account."))
                .addProperty("network-total-loss", flag("Total traffic loss is visible to this account."));
        field(schemas, HomeStats.class, "enabledModules", modules);

        field(schemas, DailyIpFlags.class, "day", new StringSchema().format("date")
                .description("UTC date of the observations in YYYY-MM-DD form."));
        var counts = new ObjectSchema().description("Distinct IP counts by flag for this UTC date. "
                + "A single IP can contribute to multiple counts. A key is omitted if the corresponding count is unavailable.")
                .additionalProperties(count("Number of distinct IP addresses with this observation flag."));
        counts.addProperty("total", count("Distinct observed IP addresses."))
                .addProperty("incoming", count("IP addresses observed on incoming connections."))
                .addProperty("peerChoked", count("IP addresses observed while the peer was choked."))
                .addProperty("peerUnchoked", count("IP addresses observed while the peer was unchoked."))
                .addProperty("clientChoked", count("IP addresses observed while the reporting client was choked."))
                .addProperty("clientUnchoked", count("IP addresses observed while the reporting client was unchoked."))
                .addProperty("notInterested", count("IP addresses with the not-interested flag."))
                .addProperty("unknown", count("IP addresses with the unknown flag."))
                .addProperty("optimisticUnchoke", count("IP addresses with the optimistic unchoke flag."))
                .addProperty("dht", count("IP addresses discovered through DHT."))
                .addProperty("pex", count("IP addresses discovered through peer exchange."))
                .addProperty("lsd", count("IP addresses discovered through local service discovery."))
                .addProperty("trackerOrOther", count("IP addresses without a DHT, PEX or LSD discovery flag."))
                .addProperty("rc4", count("IP addresses observed using RC4 encryption."))
                .addProperty("plaintext", count("IP addresses observed with the plaintext transport flag."))
                .addProperty("utp", count("IP addresses observed with uTP transport."))
                .addProperty("tcp", count("IP addresses without a uTP transport flag."));
        field(schemas, DailyIpFlags.class, "counts", counts);
    }

    private static Schema<?> timeWindows(String resource) {
        return new ObjectSchema().description("Cached counts by time window. Counts default to zero when not yet available.")
                .addProperty("allTime", count(resource + " across all retained observations."))
                .addProperty("last30Days", count(resource + " in the preceding 30 days."))
                .addProperty("last14Days", count(resource + " in the preceding 14 days."))
                .addProperty("last7Days", count(resource + " in the preceding 7 days."))
                .addProperty("last24Hours", count(resource + " in the preceding 24 hours."))
                .required(List.of("allTime", "last30Days", "last14Days", "last7Days", "last24Hours"));
    }

    private static void documentTrafficMetrics(Map<String, Schema> schemas) {
        field(schemas, DailyTraffic.class, "metrics", new ObjectSchema().description(
                "Daily metrics encoded as decimal strings, in bytes, seconds or percentage points as indicated below. "
                        + "Network-wide responses omit groups hidden from the caller by instance settings.")
                .additionalProperties(unsignedDecimal("Decimal value of the named metric."))
                .addProperty("upload", unsignedDecimal("Upload bytes reported by participating applications."))
                .addProperty("download", unsignedDecimal("Download bytes reported by participating applications."))
                .addProperty("uploadAck", unsignedDecimal("Confirmed upload bytes."))
                .addProperty("downloadAck", unsignedDecimal("Confirmed download bytes."))
                .addProperty("seeding", unsignedDecimal("Accumulated seeding activity in seconds."))
                .addProperty("downloading", unsignedDecimal("Accumulated downloading activity in seconds."))
                .addProperty("loss", unsignedDecimal("Bytes uploaded before bans in a personal daily record."))
                .addProperty("averageLoss", unsignedDecimal("Trimmed average per-user loss in bytes in a network-wide daily record."))
                .addProperty("totalLoss", unsignedDecimal("Total network-wide loss in bytes on this day."))
                .addProperty("lossRatio", unsignedDecimal("Loss as a percentage of reported upload, or a trimmed average of user percentages in a network-wide record.")));
    }

    private static void documentCareer(Map<String, Schema> schemas, OpenAPI document) {
        var metrics = new ObjectSchema().description("Career metrics encoded as decimal strings to preserve 64-bit precision.")
                .additionalProperties(decimal("Decimal value of the named metric."));
        var counts = Map.of(
                "ban", "ban reports", "feature", "client feature discoveries",
                "swarm", "swarm inspections", "observation", "peer observations");
        counts.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            metrics.addProperty(entry.getKey(), decimal("Total recorded " + entry.getValue() + "."));
            metrics.addProperty(entry.getKey() + "Recent", decimal("Recorded " + entry.getValue() + " on the current and preceding six UTC calendar dates."));
        });
        metrics.addProperty("days", decimal("Full days since the Sparkle user registered."))
                .addProperty("seeding", unsignedDecimal("Recorded seeding duration in seconds, with a fractional part when applicable."))
                .addProperty("downloading", unsignedDecimal("Recorded downloading duration in seconds, with a fractional part when applicable."));
        field(schemas, CareerView.class, "metrics", metrics);
        nullableField(schemas, CareerView.class, "traffic", "Lifetime traffic totals, or null when none have been recorded.");
        var path = document.getPaths().get("/api/ui/user/career/{uid}");
        if (path != null && path.getGet() != null) {
            path.getGet().getResponses().get("200").setDescription(
                    "Career metrics for the requested user. The 200 response is empty when privacy settings hide the data from the caller.");
        }
    }

    private static void documentOptionalSections(Map<String, Schema> schemas) {
        nullableField(schemas, SessionResponse.class, "user", "The Sparkle account, or null for an anonymous request.");
        nullableField(schemas, SessionResponse.class, "traffic", "Traffic statistics, or null when disabled or anonymous.");
        nullableField(schemas, IpQueryResult.class, "bans", "Recent ban data, or null when the query has no ban section.");
        nullableField(schemas, IpQueryResult.class, "swarms", "Recent swarm data, or null when the query has no swarm section.");
        nullableField(schemas, IpQueryResult.class, "traffic", "Recent traffic, or null when this data is unavailable.");
        nullableField(schemas, IpQueryResult.class, "torrents", "Recent torrent activity, or null when this data is unavailable.");
        Schema<?> page = schemas.get(CommentPage.class.getCanonicalName());
        if (page != null && page.getProperties().containsKey("replyQuotes")) {
            page.getProperties().get("replyQuotes").setDescription(
                    "Quotes indexed by the decimal-string ID of the comment being replied to. The quote may refer "
                            + "to an approved, visible comment on another page. Omitted when there are no quotes.");
        }
    }

    private static void nullableField(Map<String, Schema> schemas, Class<?> type, String name, String description) {
        Schema<?> model = schemas.get(type.getCanonicalName());
        if (model != null && model.getProperties().containsKey(name)) {
            Schema<?> current = model.getProperties().get(name);
            field(schemas, type, name, new ComposedSchema().addAnyOfItem(current)
                    .addAnyOfItem(new Schema<>().types(Set.of("null"))).description(description));
        }
    }

    private static void field(Map<String, Schema> schemas, Class<?> type, String name, Schema<?> value) {
        Schema<?> model = schemas.get(type.getCanonicalName());
        if (model != null) {
            model.addProperty(name, value);
        }
    }

    private static void descriptions(Map<String, Schema> schemas, Class<?> type, Map<String, String> descriptions) {
        Schema<?> model = schemas.get(type.getCanonicalName());
        if (model != null) {
            descriptions.forEach((name, description) -> {
                Schema<?> field = model.getProperties().get(name);
                if (field != null) field.setDescription(description);
            });
        }
    }

    private static Schema<?> nullable(Schema<?> schema) {
        return schema.types(new LinkedHashSet<>(List.of(schema.getType(), "null")));
    }

    private static StringSchema enumValues(Enum<?>[] values) {
        var schema = new StringSchema();
        schema.setEnum(Arrays.stream(values).map(Enum::name).toList());
        return schema;
    }

    private static Schema<?> decimal(String description) {
        return new StringSchema().pattern(DECIMAL_INTEGER).description(description).example("0");
    }

    private static Schema<?> unsignedDecimal(String description) {
        return new StringSchema().pattern(UNSIGNED_DECIMAL).description(description).example("0");
    }

    private static Schema<?> count(String description) {
        return int64(description).minimum(java.math.BigDecimal.ZERO);
    }

    private static Schema<?> int64(String description) {
        return new IntegerSchema().format("int64").description(description);
    }

    private static Schema<?> flag(String description) {
        return new BooleanSchema().description(description);
    }
}
