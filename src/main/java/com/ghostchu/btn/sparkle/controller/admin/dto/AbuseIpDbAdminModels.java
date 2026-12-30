package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbCategoryCatalog;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbClient;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbSourceExtractor;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbTemplateRenderer;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class AbuseIpDbAdminModels {
    private AbuseIpDbAdminModels() {
    }

    public record SettingsView(
            @Schema(description = "Whether an AbuseIPDB API key is currently stored.") boolean apiKeyConfigured,
            @Schema(description = "Whether browser IP lookups query AbuseIPDB.") boolean queryEnabled,
            @Schema(description = "AbuseIPDB report lookback window in days (1–365).") int maxAgeInDays,
            @Schema(description = "Redis cache TTL for lookup results in seconds.") int cacheTtlSeconds,
            @Schema(description = "HTTP timeout in milliseconds.") int timeoutMs,
            @Schema(description = "Global switch for submitting AbuseIPDB reports.") boolean reportEnabled,
            @Schema(description = "When true, reports are recorded locally as DRY_RUN without calling AbuseIPDB.") boolean reportDryRun,
            @Schema(description = "Minimum hours before the same IP can be reported again.") int reportCooldownHours,
            @Schema(description = "Exclude IPs matching the BTN allowlist.") boolean reportExcludeAllowlist,
            @Schema(description = "Enable automatic single-report queue consumption.") boolean autoSingleEnabled,
            @Schema(description = "Maximum automatic single reports per rolling 24 hours.") int autoSingleDailyCap,
            @Schema(description = "Enable scheduled automatic bulk reporting.") boolean autoBulkEnabled,
            @Schema(description = "Spring 6-field cron expression for automatic bulk reporting.") String autoBulkCron,
            @Schema(description = "Minimum remaining quota required before automated reports proceed.") int quotaReserveThreshold,
            @Schema(description = "Default AbuseIPDB category IDs.") List<Integer> defaultCategories,
            @Schema(description = "Default report comment template with {{placeholder}} tokens.") String defaultCommentTemplate,
            @Schema(description = "Most recently observed API rate limit state.", nullable = true) AbuseIpDbClient.RateLimitSnapshot rateLimit
    ) {
    }

    public record UpdateSettingsRequest(
            @Schema(description = "New API key. Leave blank or null to retain the existing key.", nullable = true) String apiKey,
            @Schema(description = "Clear the stored API key when true.") boolean clearApiKey,
            @Schema(description = "Enable browser IP lookup integration with AbuseIPDB.") boolean queryEnabled,
            @Schema(description = "AbuseIPDB lookback window in days (1–365).") int maxAgeInDays,
            @Schema(description = "Redis cache TTL for lookup results in seconds (60–86400).") int cacheTtlSeconds,
            @Schema(description = "HTTP request timeout in milliseconds (500–15000).") int timeoutMs,
            @Schema(description = "Enable AbuseIPDB report submissions.") boolean reportEnabled,
            @Schema(description = "Record reports locally without sending upstream requests when true.") boolean reportDryRun,
            @Schema(description = "Minimum cooldown hours before re-reporting the same IP (1–720).") int reportCooldownHours,
            @Schema(description = "Skip addresses matched by the BTN allowlist.") boolean reportExcludeAllowlist,
            @Schema(description = "Enable automatic single-report queue processing.") boolean autoSingleEnabled,
            @Schema(description = "Maximum automatic single reports per rolling 24 hours.") int autoSingleDailyCap,
            @Schema(description = "Enable scheduled automatic bulk reporting.") boolean autoBulkEnabled,
            @Schema(description = "Spring 6-field cron expression for automatic bulk reports.") String autoBulkCron,
            @Schema(description = "Minimum remaining quota required for automated reporting.") int quotaReserveThreshold,
            @Schema(description = "Default AbuseIPDB category IDs applied when omitted.") List<Integer> defaultCategories,
            @Schema(description = "Default comment template using {{placeholder}} tokens.") String defaultCommentTemplate
    ) {
    }

    public record TestConnectionResult(
            @Schema(description = "Whether the upstream connectivity check succeeded.") boolean ok,
            @Schema(description = "Sanitized status message describing the check outcome.") String message,
            @Schema(description = "Latest rate-limit snapshot observed during the check.", nullable = true) AbuseIpDbClient.RateLimitSnapshot rateLimit
    ) {
    }

    public record TagOption(
            @Schema(description = "IP tag identifier.") long id,
            @Schema(description = "Public IP tag name.") String name,
            @Schema(description = "Parent tag category name if assigned.", nullable = true) String categoryName,
            @Schema(description = "Whether the tag also has external subscription sources.") boolean subscribed
    ) {
    }

    public record TagCategoryOption(
            @Schema(description = "IP tag category identifier.") long id,
            @Schema(description = "IP tag category name.") String name,
            @Schema(description = "Number of approved tags assigned to the category.") long tagCount
    ) {
    }

    public record MetadataView(
            @Schema(description = "Official AbuseIPDB v2 report categories.") List<AbuseIpDbCategoryCatalog.Category> categories,
            @Schema(description = "Supported comment template placeholders and sample values.") List<AbuseIpDbTemplateRenderer.PlaceholderSpec> placeholders,
            @Schema(description = "Available BTN deny-list rule providers.") List<AbuseIpDbSourceExtractor.RuleProviderOption> ruleProviders,
            @Schema(description = "Distinct rule categories stored in BTN rules.") List<String> ruleCategories,
            @Schema(description = "Approved IP tags available for report targeting.") List<TagOption> ipTags,
            @Schema(description = "IP tag categories available for report targeting.") List<TagCategoryOption> ipTagCategories,
            @Schema(description = "Latest observed AbuseIPDB rate-limit snapshot.", nullable = true) AbuseIpDbClient.RateLimitSnapshot rateLimit
    ) {
    }

    public record TemplateView(
            @Schema(description = "Template identifier.") long id,
            @Schema(description = "Display name of the preset template.") String name,
            @Schema(description = "Default AbuseIPDB category IDs associated with this template.") List<Integer> categories,
            @Schema(description = "Comment template supporting {{placeholder}} tokens.") String commentTemplate,
            @Schema(description = "Display ordering value.") int sortOrder,
            @Schema(description = "Creation timestamp.") OffsetDateTime createdAt,
            @Schema(description = "Last update timestamp.") OffsetDateTime updatedAt
    ) {
    }

    public record TemplateRequest(
            @Schema(description = "Display name of the preset template.") String name,
            @Schema(description = "Default AbuseIPDB category IDs.") List<Integer> categories,
            @Schema(description = "Comment template text (1–1024 characters).") String commentTemplate,
            @Schema(description = "Display ordering value.") int sortOrder
    ) {
    }

    public record PolicyView(
            @Schema(description = "Policy identifier.") long id,
            @Schema(description = "Policy display name.") String name,
            @Schema(description = "Whether the policy is active.") boolean enabled,
            @Schema(description = "Source type: RULE_PROVIDER, RULE_CATEGORY, IP_TAG, or IP_TAG_CATEGORY.") String sourceType,
            @Schema(description = "Target source identifier or numeric tag/category ID.") String sourceKey,
            @Schema(description = "Submission mode: AUTO_BULK or AUTO_SINGLE.") String submitMode,
            @Schema(description = "AbuseIPDB category IDs applied by this policy.") List<Integer> categories,
            @Schema(description = "Optional custom comment template overriding the global default.", nullable = true) String commentTemplate,
            @Schema(description = "Minimum ban count required within the configured window.") int minBanCount,
            @Schema(description = "Minimum distinct reporting BTN applications required.") int minDistinctApps,
            @Schema(description = "Lookback window in hours for threshold evaluation.") int banWindowHours,
            @Schema(description = "Whether approved user-submitted tag entries are included.") boolean includeUserTags,
            @Schema(description = "Whether external subscription/ASN tag entries are included.") boolean includeSubscriptions,
            @Schema(description = "Creation timestamp.") OffsetDateTime createdAt,
            @Schema(description = "Last update timestamp.") OffsetDateTime updatedAt
    ) {
    }

    public record PolicyRequest(
            @Schema(description = "Policy display name.") String name,
            @Schema(description = "Whether the policy is active.") boolean enabled,
            @Schema(description = "Source type: RULE_PROVIDER, RULE_CATEGORY, IP_TAG, or IP_TAG_CATEGORY.") String sourceType,
            @Schema(description = "Target source identifier or numeric tag/category ID.") String sourceKey,
            @Schema(description = "Submission mode: AUTO_BULK or AUTO_SINGLE.") String submitMode,
            @Schema(description = "AbuseIPDB category IDs applied by this policy.") List<Integer> categories,
            @Schema(description = "Optional custom comment template overriding the global default.", nullable = true) String commentTemplate,
            @Schema(description = "Minimum ban count required within the configured window.") int minBanCount,
            @Schema(description = "Minimum distinct reporting BTN applications required.") int minDistinctApps,
            @Schema(description = "Lookback window in hours for threshold evaluation (1–720).") int banWindowHours,
            @Schema(description = "Whether approved user-submitted tag entries are included.") boolean includeUserTags,
            @Schema(description = "Whether external subscription/ASN tag entries are included.") boolean includeSubscriptions
    ) {
    }

    public record TemplatePreviewRequest(
            @Schema(description = "Template text to render. Falls back to the global default when omitted.", nullable = true) String template,
            @Schema(description = "Optional literal IP used to load live BTN context for preview.", nullable = true) String ip,
            @Schema(description = "Optional source type label for preview context.", nullable = true) String sourceType,
            @Schema(description = "Optional rule name for preview context.", nullable = true) String ruleName,
            @Schema(description = "Optional tag name for preview context.", nullable = true) String tagName,
            @Schema(description = "Optional lookback window in hours for preview context.", nullable = true) Integer banWindowHours
    ) {
    }

    public record TemplatePreviewResponse(
            @Schema(description = "Sanitized rendered comment string.") String rendered,
            @Schema(description = "Character length of the rendered comment.") int length
    ) {
    }

    public record ManualSingleReportRequest(
            @Schema(description = "Single public IPv4 or IPv6 address to report.") String ip,
            @Schema(description = "AbuseIPDB category IDs to attach.") List<Integer> categories,
            @Schema(description = "Optional comment or template text.", nullable = true) String comment,
            @Schema(description = "Optional preset template ID used when comment is omitted.", nullable = true) Long templateId,
            @Schema(description = "Bypass cooldown deduplication when true.") boolean ignoreCooldown
    ) {
    }

    public record ManualBulkRequest(
            @Schema(description = "MANUAL, RULE_PROVIDER, RULE_CATEGORY, IP_TAG, or IP_TAG_CATEGORY.") String inputMode,
            @Schema(description = "Newline/comma-separated IP text when inputMode is MANUAL.", nullable = true) String rawIps,
            @Schema(description = "Rule provider ID, rule category, tag ID, or tag category ID.", nullable = true) String sourceKey,
            @Schema(description = "Include approved user-submitted IP tag entries when extracting from tags.") boolean includeUserTags,
            @Schema(description = "Include external subscription/ASN IP tag entries when extracting from tags.") boolean includeSubscriptions,
            @Schema(description = "AbuseIPDB category IDs to attach to eligible rows.") List<Integer> categories,
            @Schema(description = "Optional comment template supporting {{placeholder}} tokens.", nullable = true) String commentTemplate,
            @Schema(description = "Bypass cooldown deduplication when true.") boolean ignoreCooldown,
            @Schema(description = "Lookback window in hours used for placeholder enrichment.") int banWindowHours,
            @Schema(description = "When true, extract distinct single IPs observed in ban_history within banWindowHours for CIDR inputs instead of skipping CIDRs.") boolean extractCidrHits
    ) {
    }

    public record PreviewItem(
            @Schema(description = "Original input token before normalization.") String input,
            @Schema(description = "Normalized IP address or CIDR.", nullable = true) String ip,
            @Schema(description = "Source classification for this entry.") String sourceType,
            @Schema(description = "Source display name.", nullable = true) String sourceName,
            @Schema(description = "Evaluation outcome: READY, SKIPPED_*, or INVALID.") String status,
            @Schema(description = "Rendered comment when status is READY.", nullable = true) String comment,
            @Schema(description = "Explanation when skipped or invalid.", nullable = true) String reason
    ) {
    }

    public record BulkPreviewResponse(
            @Schema(description = "Total evaluated candidate entries.") int totalCount,
            @Schema(description = "Count of entries eligible for submission.") int readyCount,
            @Schema(description = "Count skipped due to allowlist match.") int skippedAllowlist,
            @Schema(description = "Count skipped due to active cooldown window.") int skippedCooldown,
            @Schema(description = "Count skipped because input is a CIDR range.") int skippedCidr,
            @Schema(description = "Count skipped because address is non-public.") int skippedNonPublic,
            @Schema(description = "Count rejected as invalid IP syntax.") int invalidCount,
            @Schema(description = "Sampled preview rows capped for UI responsiveness.") List<PreviewItem> items,
            @Schema(description = "Whether the preview list was truncated.") boolean truncated,
            @Schema(description = "Rendered comment preview after placeholder substitution (uses the first READY item when present, otherwise sample values).", nullable = true) String sampleComment
    ) {
    }

    public record BatchView(
            @Schema(description = "Batch identifier.") long id,
            @Schema(description = "Submission mode: MANUAL_SINGLE, MANUAL_BULK, AUTO_SINGLE, or AUTO_BULK.") String mode,
            @Schema(description = "Triggering policy ID for automated batches.", nullable = true) Long policyId,
            @Schema(description = "Actor or policy identifier that initiated the batch.") String triggerSource,
            @Schema(description = "Whether the batch executed in dry-run mode.") boolean dryRun,
            @Schema(description = "Batch status: PENDING, RUNNING, COMPLETED, PARTIAL, or FAILED.") String status,
            @Schema(description = "Total records processed in this batch.") int totalCount,
            @Schema(description = "Records submitted or recorded in dry-run mode.") int submittedCount,
            @Schema(description = "Records skipped by guardrails or deduplication.") int skippedCount,
            @Schema(description = "Records that failed upstream submission.") int failedCount,
            @Schema(description = "Remaining API quota reported after the batch.", nullable = true) Integer rateLimitRemaining,
            @Schema(description = "Sanitized batch error summary if any.", nullable = true) String errorSummary,
            @Schema(description = "Decimal user ID of the administrator who initiated the batch.", nullable = true) String operatorId,
            @Schema(description = "Timestamp when the batch was created.") OffsetDateTime createdAt,
            @Schema(description = "Timestamp when batch processing finished.", nullable = true) OffsetDateTime finishedAt
    ) {
    }

    public record RecordView(
            @Schema(description = "Record identifier.") long id,
            @Schema(description = "Parent batch identifier.") long batchId,
            @Schema(description = "Policy identifier for automated entries.", nullable = true) Long policyId,
            @Schema(description = "Normalized IP address or CIDR.") String ip,
            @Schema(description = "Source classification for this record.") String sourceType,
            @Schema(description = "Source display name.", nullable = true) String sourceName,
            @Schema(description = "AbuseIPDB category IDs attached to this record.") List<Integer> categories,
            @Schema(description = "Rendered comment text.", nullable = true) String comment,
            @Schema(description = "Record outcome status.") String status,
            @Schema(description = "Sanitized skip or failure reason.", nullable = true) String errorSummary,
            @Schema(description = "Decimal user ID of the initiating administrator.", nullable = true) String operatorId,
            @Schema(description = "Record creation timestamp.") OffsetDateTime createdAt,
            @Schema(description = "Timestamp when successfully submitted upstream.", nullable = true) OffsetDateTime reportedAt
    ) {
    }

    public record ManualSingleReportResponse(
            @Schema(description = "Audit batch created for the single report.") BatchView batch,
            @Schema(description = "Recorded outcome for the submitted IP.") RecordView record
    ) {
    }
}
