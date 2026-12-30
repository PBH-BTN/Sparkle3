package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.*;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportBatch;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportPolicy;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportRecord;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportTemplate;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportBatchMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportPolicyMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportRecordMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import inet.ipaddr.IPAddress;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class AbuseIpDbReportService {
    public static final String MANUAL_BULK_TASK_ID = "abuseipdb-manual-bulk-report";
    private static final int BULK_CHUNK_SIZE = 10_000;
    private static final int PREVIEW_LIMIT = 500;
    private static final int MAX_MANUAL_BULK_INPUT = 20_000;
    private static final Set<String> VALID_SOURCE_TYPES = Set.of(
            "RULE_PROVIDER", "RULE_CATEGORY", "IP_TAG", "IP_TAG_CATEGORY"
    );
    private static final Set<String> VALID_SUBMIT_MODES = Set.of("AUTO_BULK", "AUTO_SINGLE");

    private final AbuseIpDbSettingsService settingsService;
    private final AbuseIpDbClient client;
    private final AbuseIpDbTemplateRenderer templateRenderer;
    private final AbuseIpDbSourceExtractor sourceExtractor;
    private final AbuseIpDbReportTemplateMapper templateMapper;
    private final AbuseIpDbReportPolicyMapper policyMapper;
    private final AbuseIpDbReportBatchMapper batchMapper;
    private final AbuseIpDbReportRecordMapper recordMapper;
    private final IpTagMapper ipTagMapper;
    private final ObjectMapper objectMapper;
    private final TaskStatusService taskStatusService;

    public SettingsView settingsView() {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        return toSettingsView(settings);
    }

    public SettingsView updateSettings(UpdateSettingsRequest request, @Nullable Long operatorId) throws BusinessException {
        AbuseIpDbSettingsService.Settings updated = settingsService.update(
                new AbuseIpDbSettingsService.UpdateRequest(
                        request.apiKey(),
                        request.clearApiKey(),
                        request.queryEnabled(),
                        request.maxAgeInDays(),
                        request.cacheTtlSeconds(),
                        request.timeoutMs(),
                        request.reportEnabled(),
                        request.reportDryRun(),
                        request.reportCooldownHours(),
                        request.reportExcludeAllowlist(),
                        request.autoSingleEnabled(),
                        request.autoSingleDailyCap(),
                        request.autoBulkEnabled(),
                        request.autoBulkCron(),
                        request.quotaReserveThreshold(),
                        request.defaultCategories(),
                        request.defaultCommentTemplate()
                ),
                operatorId
        );
        return toSettingsView(updated);
    }

    public TestConnectionResult testConnection() {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        if (!settings.hasApiKey()) {
            return new TestConnectionResult(false, "API key is not configured", client.currentRateLimit());
        }
        AbuseIpDbClient.CheckCallResult result = client.check("1.1.1.1", 1, settings.apiKey(), settings.timeoutMs(), false);
        if (result.success()) {
            return new TestConnectionResult(true, "Connection succeeded", result.rateLimit());
        }
        return new TestConnectionResult(
                false,
                result.errorSummary() == null ? "Connection failed" : result.errorSummary(),
                result.rateLimit()
        );
    }

    public MetadataView metadata() {
        List<TagOption> tags = ipTagMapper.list(0, null).stream()
                .map(t -> new TagOption(t.id(), t.name(), t.categoryName(), t.subscribed()))
                .toList();
        List<TagCategoryOption> tagCategories = ipTagMapper.listCategories().stream()
                .map(c -> new TagCategoryOption(c.id(), c.name(), c.tagCount()))
                .toList();
        return new MetadataView(
                AbuseIpDbCategoryCatalog.all(),
                templateRenderer.placeholders(),
                sourceExtractor.listRuleProviders(),
                sourceExtractor.listRuleCategories(),
                tags,
                tagCategories,
                client.currentRateLimit()
        );
    }

    public TemplatePreviewResponse previewTemplate(TemplatePreviewRequest request) {
        String template = request.template() == null || request.template().isBlank()
                ? settingsService.get().defaultCommentTemplate()
                : request.template();
        if (request.ip() != null && !request.ip().isBlank()) {
            try {
                IpScope scope = IpScope.parse(request.ip());
                AbuseIpDbSourceExtractor.CandidateEntry entry = new AbuseIpDbSourceExtractor.CandidateEntry(
                        scope.normalizedAddress(),
                        blankToDefault(request.sourceType(), "MANUAL"),
                        blankToDefault(request.ruleName(), blankToDefault(request.tagName(), "preview")),
                        blankToDefault(request.ruleName(), ""),
                        "",
                        blankToDefault(request.tagName(), ""),
                        ""
                );
                int window = request.banWindowHours() == null || request.banWindowHours() <= 0
                        ? 24
                        : Math.min(request.banWindowHours(), 720);
                String rendered = templateRenderer.render(template, sourceExtractor.buildContext(entry, scope, window));
                return new TemplatePreviewResponse(rendered, rendered.length());
            } catch (BusinessException ignored) {
                // Fall back to sample preview when IP is invalid
            }
        }
        String rendered = templateRenderer.renderSample(template);
        return new TemplatePreviewResponse(rendered, rendered.length());
    }

    // ---- Template CRUD ----

    public List<TemplateView> listTemplates() {
        return templateMapper.selectList(
                new QueryWrapper<AbuseIpDbReportTemplate>()
                        .orderByAsc("sort_order")
                        .orderByAsc("id")
        ).stream().map(this::toTemplateView).toList();
    }

    @Transactional
    public TemplateView createTemplate(TemplateRequest request) throws BusinessException {
        TemplateRequest validated = validateTemplate(request);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AbuseIpDbReportTemplate entity = new AbuseIpDbReportTemplate()
                .setName(validated.name())
                .setCategoriesJson(writeCategories(validated.categories()))
                .setCommentTemplate(validated.commentTemplate())
                .setSortOrder(validated.sortOrder())
                .setCreatedAt(now)
                .setUpdatedAt(now);
        templateMapper.insert(entity);
        return toTemplateView(entity);
    }

    @Transactional
    public TemplateView updateTemplate(long id, TemplateRequest request) throws BusinessException {
        AbuseIpDbReportTemplate entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Report template not found");
        }
        TemplateRequest validated = validateTemplate(request);
        entity.setName(validated.name())
                .setCategoriesJson(writeCategories(validated.categories()))
                .setCommentTemplate(validated.commentTemplate())
                .setSortOrder(validated.sortOrder())
                .setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        templateMapper.updateById(entity);
        return toTemplateView(entity);
    }

    @Transactional
    public void deleteTemplate(long id) throws BusinessException {
        if (templateMapper.deleteById(id) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Report template not found");
        }
    }

    // ---- Policy CRUD ----

    public List<PolicyView> listPolicies() {
        return policyMapper.selectList(
                new QueryWrapper<AbuseIpDbReportPolicy>().orderByAsc("id")
        ).stream().map(this::toPolicyView).toList();
    }

    @Transactional
    public PolicyView createPolicy(PolicyRequest request) throws BusinessException {
        PolicyRequest validated = validatePolicy(request);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AbuseIpDbReportPolicy entity = new AbuseIpDbReportPolicy()
                .setName(validated.name())
                .setEnabled(validated.enabled())
                .setSourceType(validated.sourceType())
                .setSourceKey(validated.sourceKey())
                .setSubmitMode(validated.submitMode())
                .setCategoriesJson(writeCategories(validated.categories()))
                .setCommentTemplate(validated.commentTemplate())
                .setMinBanCount(validated.minBanCount())
                .setMinDistinctApps(validated.minDistinctApps())
                .setBanWindowHours(validated.banWindowHours())
                .setIncludeUserTags(validated.includeUserTags())
                .setIncludeSubscriptions(validated.includeSubscriptions())
                .setCreatedAt(now)
                .setUpdatedAt(now);
        policyMapper.insert(entity);
        return toPolicyView(entity);
    }

    @Transactional
    public PolicyView updatePolicy(long id, PolicyRequest request) throws BusinessException {
        AbuseIpDbReportPolicy entity = policyMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Report policy not found");
        }
        PolicyRequest validated = validatePolicy(request);
        entity.setName(validated.name())
                .setEnabled(validated.enabled())
                .setSourceType(validated.sourceType())
                .setSourceKey(validated.sourceKey())
                .setSubmitMode(validated.submitMode())
                .setCategoriesJson(writeCategories(validated.categories()))
                .setCommentTemplate(validated.commentTemplate())
                .setMinBanCount(validated.minBanCount())
                .setMinDistinctApps(validated.minDistinctApps())
                .setBanWindowHours(validated.banWindowHours())
                .setIncludeUserTags(validated.includeUserTags())
                .setIncludeSubscriptions(validated.includeSubscriptions())
                .setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        policyMapper.updateById(entity);
        return toPolicyView(entity);
    }

    @Transactional
    public void deletePolicy(long id) throws BusinessException {
        if (policyMapper.deleteById(id) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Report policy not found");
        }
    }

    // ---- Manual Single Report ----

    public ManualSingleReportResponse submitManualSingle(ManualSingleReportRequest request, @Nullable Long operatorId)
            throws BusinessException {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        ensureReportingReady(settings);

        IpScope scope = IpScope.parse(request.ip());
        int hostPrefix = scope.version() == 4 ? 32 : 128;
        if (scope.prefixLength() != hostPrefix) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Only single IP addresses can be reported to AbuseIPDB");
        }
        if (!scope.globallyRoutable()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Only globally routable public IP addresses can be reported");
        }

        List<Integer> categories = AbuseIpDbCategoryCatalog.normalize(request.categories());
        if (categories.isEmpty()) {
            categories = settings.defaultCategories();
        }
        String comment = resolveSingleComment(request, scope, settings);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String status = null;
        String reason = null;
        if (settings.reportExcludeAllowlist()) {
            List<IPAddress> allowlist = sourceExtractor.loadAllowlistBlocks();
            if (sourceExtractor.isAllowlisted(scope, allowlist)) {
                status = "SKIPPED_ALLOWLIST";
                reason = "Address matches the BTN allowlist";
            }
        }
        if (status == null && !request.ignoreCooldown()) {
            OffsetDateTime since = now.minusHours(settings.reportCooldownHours());
            if (recordMapper.countActiveSince(scope.normalizedAddress(), since) > 0) {
                status = "SKIPPED_COOLDOWN";
                reason = "Address was already reported within the cooldown window";
            }
        }

        Integer remaining = null;
        if (status == null) {
            if (settings.reportDryRun()) {
                status = "DRY_RUN";
            } else {
                AbuseIpDbClient.ReportCallResult call = client.report(
                        scope.normalizedAddress(),
                        categories,
                        comment,
                        now,
                        settings.apiKey(),
                        settings.timeoutMs()
                );
                if (call.rateLimit() != null) {
                    remaining = call.rateLimit().remaining();
                }
                if (call.success()) {
                    status = "SUBMITTED";
                } else {
                    status = "FAILED";
                    reason = call.errorSummary();
                }
            }
        }

        boolean submitted = "SUBMITTED".equals(status) || "DRY_RUN".equals(status);
        boolean failed = "FAILED".equals(status);
        boolean skipped = !submitted && !failed;
        String batchStatus = failed ? "FAILED" : "COMPLETED";

        AbuseIpDbReportBatch batch = new AbuseIpDbReportBatch()
                .setMode("MANUAL_SINGLE")
                .setTriggerSource(operatorId == null ? "admin" : "uid:" + operatorId)
                .setDryRun(settings.reportDryRun())
                .setStatus(batchStatus)
                .setTotalCount(1)
                .setSubmittedCount(submitted ? 1 : 0)
                .setSkippedCount(skipped ? 1 : 0)
                .setFailedCount(failed ? 1 : 0)
                .setRateLimitRemaining(remaining)
                .setErrorSummary(failed ? reason : null)
                .setOperatorId(operatorId)
                .setCreatedAt(now)
                .setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC));
        batchMapper.insert(batch);

        AbuseIpDbReportRecord record = new AbuseIpDbReportRecord()
                .setBatchId(batch.getId())
                .setIp(scope.normalizedAddress())
                .setSourceType("MANUAL")
                .setSourceName("IP Query")
                .setCategoriesJson(writeCategories(categories))
                .setComment(comment)
                .setStatus(status)
                .setErrorSummary(reason)
                .setOperatorId(operatorId)
                .setCreatedAt(now)
                .setReportedAt("SUBMITTED".equals(status) ? now : null);
        recordMapper.insert(record);

        return new ManualSingleReportResponse(toBatchView(batch), toRecordView(record));
    }

    // ---- Manual Bulk Preview & Submit ----

    public BulkPreviewResponse previewManualBulk(ManualBulkRequest request) throws BusinessException {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        List<Integer> categories = resolveCategories(request.categories(), settings);
        String template = blankToDefault(request.commentTemplate(), settings.defaultCommentTemplate());
        List<AbuseIpDbSourceExtractor.CandidateEntry> candidates = collectManualBulkCandidates(request);
        List<IPAddress> allowlist = settings.reportExcludeAllowlist() ? sourceExtractor.loadAllowlistBlocks() : List.of();
        OffsetDateTime cooldownSince = OffsetDateTime.now(ZoneOffset.UTC).minusHours(settings.reportCooldownHours());
        int windowHours = request.banWindowHours() > 0 ? Math.min(request.banWindowHours(), 720) : 24;

        int ready = 0;
        int skipAllow = 0;
        int skipCooldown = 0;
        int skipCidr = 0;
        int skipNonPublic = 0;
        int invalid = 0;
        Set<String> seenIps = new LinkedHashSet<>();
        List<PreviewItem> items = new ArrayList<>();
        boolean truncated = false;
        String sampleComment = null;

        for (AbuseIpDbSourceExtractor.CandidateEntry entry : candidates) {
            IpScope scope;
            try {
                scope = IpScope.parse(entry.rawInput());
            } catch (BusinessException exception) {
                invalid++;
                if (items.size() < PREVIEW_LIMIT) {
                    items.add(new PreviewItem(entry.rawInput(), null, entry.sourceType(), entry.sourceName(),
                            "INVALID", null, "Invalid IP address"));
                } else {
                    truncated = true;
                }
                continue;
            }
            int hostPrefix = scope.version() == 4 ? 32 : 128;
            List<SingleCandidate> toEvaluate = new ArrayList<>();
            if (scope.prefixLength() != hostPrefix) {
                if (!request.extractCidrHits()) {
                    skipCidr++;
                    addPreviewItem(items, new PreviewItem(entry.rawInput(), scope.canonicalCidr(), entry.sourceType(),
                            entry.sourceName(), "SKIPPED_CIDR", null, "CIDR ranges are not expanded"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }
                if (!scope.globallyRoutable()) {
                    skipNonPublic++;
                    addPreviewItem(items, new PreviewItem(entry.rawInput(), scope.canonicalCidr(), entry.sourceType(),
                            entry.sourceName(), "SKIPPED_NON_PUBLIC", null, "Non-public CIDR"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }
                int remaining = Math.max(0, MAX_MANUAL_BULK_INPUT - seenIps.size());
                if (remaining == 0) {
                    truncated = true;
                    break;
                }
                List<String> hits = sourceExtractor.extractHitIpsInCidr(scope.canonicalCidr(), windowHours, remaining);
                if (hits.isEmpty()) {
                    skipCidr++;
                    addPreviewItem(items, new PreviewItem(entry.rawInput(), scope.canonicalCidr(), entry.sourceType(),
                            entry.sourceName(), "SKIPPED_CIDR", null,
                            "No ban hits in CIDR within " + windowHours + "h window"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }
                String extractedNote = "Extracted from " + scope.canonicalCidr();
                for (String hitIp : hits) {
                    IpScope hitScope;
                    try {
                        hitScope = IpScope.parse(hitIp);
                    } catch (BusinessException ignored) {
                        continue;
                    }
                    AbuseIpDbSourceExtractor.CandidateEntry hitEntry = new AbuseIpDbSourceExtractor.CandidateEntry(
                            hitScope.normalizedAddress(),
                            entry.sourceType(),
                            entry.sourceName(),
                            entry.ruleName(),
                            entry.ruleCategory(),
                            entry.tagName(),
                            entry.tagCategory()
                    );
                    toEvaluate.add(new SingleCandidate(hitEntry, hitScope, extractedNote));
                }
            } else {
                toEvaluate.add(new SingleCandidate(entry, scope, null));
            }

            for (SingleCandidate candidate : toEvaluate) {
                AbuseIpDbSourceExtractor.CandidateEntry cEntry = candidate.entry();
                IpScope cScope = candidate.scope();
                if (!seenIps.add(cScope.normalizedAddress())) {
                    continue;
                }
                if (!cScope.globallyRoutable()) {
                    skipNonPublic++;
                    addPreviewItem(items, new PreviewItem(cEntry.rawInput(), cScope.normalizedAddress(), cEntry.sourceType(),
                            cEntry.sourceName(), "SKIPPED_NON_PUBLIC", null, "Non-public address"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }
                if (!allowlist.isEmpty() && sourceExtractor.isAllowlisted(cScope, allowlist)) {
                    skipAllow++;
                    addPreviewItem(items, new PreviewItem(cEntry.rawInput(), cScope.normalizedAddress(), cEntry.sourceType(),
                            cEntry.sourceName(), "SKIPPED_ALLOWLIST", null, "Matches BTN allowlist"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }
                if (!request.ignoreCooldown() && recordMapper.countActiveSince(cScope.normalizedAddress(), cooldownSince) > 0) {
                    skipCooldown++;
                    addPreviewItem(items, new PreviewItem(cEntry.rawInput(), cScope.normalizedAddress(), cEntry.sourceType(),
                            cEntry.sourceName(), "SKIPPED_COOLDOWN", null, "Within cooldown window"));
                    if (items.size() >= PREVIEW_LIMIT) truncated = true;
                    continue;
                }

                ready++;
                if (items.size() < PREVIEW_LIMIT) {
                    String comment = templateRenderer.render(template, sourceExtractor.buildContext(cEntry, cScope, windowHours));
                    if (sampleComment == null) {
                        sampleComment = comment;
                    }
                    items.add(new PreviewItem(cEntry.rawInput(), cScope.normalizedAddress(), cEntry.sourceType(),
                            cEntry.sourceName(), "READY", comment, candidate.readyReason()));
                } else {
                    truncated = true;
                }
            }
        }
        if (sampleComment == null) {
            sampleComment = templateRenderer.renderSample(template);
        }
        return new BulkPreviewResponse(
                ready + skipAllow + skipCooldown + skipCidr + skipNonPublic + invalid,
                ready, skipAllow, skipCooldown, skipCidr, skipNonPublic, invalid,
                items, truncated, sampleComment
        );
    }

    public BatchView submitManualBulk(ManualBulkRequest request, @Nullable Long operatorId) throws BusinessException {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        ensureReportingReady(settings);
        List<Integer> categories = resolveCategories(request.categories(), settings);
        String template = blankToDefault(request.commentTemplate(), settings.defaultCommentTemplate());
        List<AbuseIpDbSourceExtractor.CandidateEntry> candidates = collectManualBulkCandidates(request);
        if (candidates.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "No IP addresses provided or extracted from the selected source");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AbuseIpDbReportBatch batch = new AbuseIpDbReportBatch()
                .setMode("MANUAL_BULK")
                .setTriggerSource(operatorId == null ? "admin:" + request.inputMode() : "uid:" + operatorId + ":" + request.inputMode())
                .setDryRun(settings.reportDryRun())
                .setStatus("PENDING")
                .setTotalCount(candidates.size())
                .setSubmittedCount(0)
                .setSkippedCount(0)
                .setFailedCount(0)
                .setOperatorId(operatorId)
                .setCreatedAt(now);
        batchMapper.insert(batch);

        Long batchId = batch.getId();
        Thread.startVirtualThread(() -> {
            TaskStatusService.TaskExecution execution = taskStatusService.begin(MANUAL_BULK_TASK_ID, "MANUAL");
            try {
                executeBulkBatch(batchId, null, candidates, categories, template,
                        request.ignoreCooldown(), request.banWindowHours() > 0 ? request.banWindowHours() : 24,
                        0, 0, operatorId, settings, false, request.extractCidrHits());
                execution.success("Completed manual bulk batch #" + batchId);
            } catch (Exception exception) {
                log.warn("Manual bulk AbuseIPDB batch {} failed", batchId, exception);
                batchMapper.updateById(new AbuseIpDbReportBatch()
                        .setId(batchId)
                        .setStatus("FAILED")
                        .setErrorSummary("Bulk execution failed")
                        .setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC)));
                execution.failure(exception);
            }
        });

        return toBatchView(batch);
    }

    // ---- Automated Bulk Reporting ----

    public String runAutoBulk(boolean manualTrigger) {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        if (!settings.hasApiKey() || !settings.reportEnabled()) {
            return "SKIPPED:AbuseIPDB reporting is disabled or API key is missing";
        }
        if (!manualTrigger && !settings.autoBulkEnabled()) {
            return "SKIPPED:Automatic bulk reporting is disabled";
        }
        if (!settings.reportDryRun() && isQuotaReserved(settings)) {
            return "SKIPPED:Remaining quota is at or below reserve threshold";
        }

        List<AbuseIpDbReportPolicy> policies = policyMapper.selectList(
                new QueryWrapper<AbuseIpDbReportPolicy>()
                        .eq("enabled", true)
                        .eq("submit_mode", "AUTO_BULK")
                        .orderByAsc("id")
        );
        if (policies.isEmpty()) {
            return "SKIPPED:No enabled AUTO_BULK policies";
        }

        int processed = 0;
        for (AbuseIpDbReportPolicy policy : policies) {
            if (!settings.reportDryRun() && isQuotaReserved(settings)) {
                break;
            }
            List<AbuseIpDbSourceExtractor.CandidateEntry> candidates = sourceExtractor.extractFromSource(
                    policy.getSourceType(),
                    policy.getSourceKey(),
                    Boolean.TRUE.equals(policy.getIncludeUserTags()),
                    Boolean.TRUE.equals(policy.getIncludeSubscriptions()),
                    BULK_CHUNK_SIZE
            );
            if (candidates.isEmpty()) {
                continue;
            }
            AbuseIpDbReportBatch batch = new AbuseIpDbReportBatch()
                    .setMode("AUTO_BULK")
                    .setPolicyId(policy.getId())
                    .setTriggerSource("policy:" + policy.getName())
                    .setDryRun(settings.reportDryRun())
                    .setStatus("RUNNING")
                    .setTotalCount(candidates.size())
                    .setSubmittedCount(0)
                    .setSkippedCount(0)
                    .setFailedCount(0)
                    .setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
            batchMapper.insert(batch);

            List<Integer> categories = readCategories(policy.getCategoriesJson(), settings.defaultCategories());
            String template = blankToDefault(policy.getCommentTemplate(), settings.defaultCommentTemplate());
            executeBulkBatch(
                    batch.getId(),
                    policy.getId(),
                    candidates,
                    categories,
                    template,
                    false,
                    policy.getBanWindowHours() == null ? 24 : policy.getBanWindowHours(),
                    policy.getMinBanCount() == null ? 0 : policy.getMinBanCount(),
                    policy.getMinDistinctApps() == null ? 0 : policy.getMinDistinctApps(),
                    null,
                    settings,
                    true,
                    false
            );
            processed++;
        }
        return "SUCCESS:Processed " + processed + " auto-bulk policies";
    }

    // ---- Automated Single Queue ----

    public String drainAutoSingleQueue() {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        if (!settings.hasApiKey() || !settings.reportEnabled() || !settings.autoSingleEnabled()) {
            return "SKIPPED:Automatic single reporting is disabled";
        }
        if (!settings.reportDryRun() && isQuotaReserved(settings)) {
            return "SKIPPED:Remaining quota is at or below reserve threshold";
        }

        // Enqueue new candidates from enabled AUTO_SINGLE policies first.
        enqueueAutoSingleCandidates(settings);

        OffsetDateTime dayAgo = OffsetDateTime.now(ZoneOffset.UTC).minusHours(24);
        long usedToday = recordMapper.countAutoSubmittedSince(dayAgo);
        long remainingCap = settings.autoSingleDailyCap() - usedToday;
        if (remainingCap <= 0 && !settings.reportDryRun()) {
            return "SKIPPED:Daily automatic single-report cap reached";
        }

        int fetchLimit = (int) Math.min(Math.max(remainingCap, 1), 25);
        List<AbuseIpDbReportRecord> queued = recordMapper.selectList(
                new QueryWrapper<AbuseIpDbReportRecord>()
                        .eq("status", "QUEUED")
                        .orderByAsc("created_at")
                        .last("LIMIT " + fetchLimit)
        );
        if (queued.isEmpty()) {
            return "SKIPPED:No queued single reports";
        }

        int submitted = 0;
        int failed = 0;
        for (AbuseIpDbReportRecord record : queued) {
            if (!settings.reportDryRun() && isQuotaReserved(settings)) {
                break;
            }
            List<Integer> categories = readCategories(record.getCategoriesJson(), settings.defaultCategories());
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            if (settings.reportDryRun()) {
                record.setStatus("DRY_RUN").setReportedAt(null);
                recordMapper.updateById(record);
                submitted++;
            } else {
                AbuseIpDbClient.ReportCallResult call = client.report(
                        record.getIp(), categories, record.getComment(), now,
                        settings.apiKey(), settings.timeoutMs()
                );
                if (call.success()) {
                    record.setStatus("SUBMITTED").setReportedAt(now).setErrorSummary(null);
                    submitted++;
                } else {
                    record.setStatus("FAILED").setErrorSummary(call.errorSummary());
                    failed++;
                    if (call.statusCode() == 429) {
                        recordMapper.updateById(record);
                        break;
                    }
                }
                recordMapper.updateById(record);
            }
        }
        return "SUCCESS:Processed single queue submitted=" + submitted + " failed=" + failed;
    }

    private void enqueueAutoSingleCandidates(AbuseIpDbSettingsService.Settings settings) {
        List<AbuseIpDbReportPolicy> policies = policyMapper.selectList(
                new QueryWrapper<AbuseIpDbReportPolicy>()
                        .eq("enabled", true)
                        .eq("submit_mode", "AUTO_SINGLE")
                        .orderByAsc("id")
        );
        if (policies.isEmpty()) {
            return;
        }
        List<IPAddress> allowlist = settings.reportExcludeAllowlist() ? sourceExtractor.loadAllowlistBlocks() : List.of();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime cooldownSince = now.minusHours(settings.reportCooldownHours());

        for (AbuseIpDbReportPolicy policy : policies) {
            List<AbuseIpDbSourceExtractor.CandidateEntry> candidates = sourceExtractor.extractFromSource(
                    policy.getSourceType(),
                    policy.getSourceKey(),
                    Boolean.TRUE.equals(policy.getIncludeUserTags()),
                    Boolean.TRUE.equals(policy.getIncludeSubscriptions()),
                    500
            );
            if (candidates.isEmpty()) {
                continue;
            }
            List<Integer> categories = readCategories(policy.getCategoriesJson(), settings.defaultCategories());
            String categoriesJson = writeCategories(categories);
            String template = blankToDefault(policy.getCommentTemplate(), settings.defaultCommentTemplate());
            int window = policy.getBanWindowHours() == null ? 24 : policy.getBanWindowHours();
            int minBans = policy.getMinBanCount() == null ? 0 : policy.getMinBanCount();
            int minApps = policy.getMinDistinctApps() == null ? 0 : policy.getMinDistinctApps();

            List<AbuseIpDbReportRecord> toQueue = new ArrayList<>();
            for (AbuseIpDbSourceExtractor.CandidateEntry entry : candidates) {
                IpScope scope;
                try {
                    scope = IpScope.parse(entry.rawInput());
                } catch (BusinessException ignored) {
                    continue;
                }
                int hostPrefix = scope.version() == 4 ? 32 : 128;
                if (scope.prefixLength() != hostPrefix || !scope.globallyRoutable()) {
                    continue;
                }
                if (!allowlist.isEmpty() && sourceExtractor.isAllowlisted(scope, allowlist)) {
                    continue;
                }
                if (recordMapper.countActiveSince(scope.normalizedAddress(), cooldownSince) > 0) {
                    continue;
                }
                AbuseIpDbTemplateRenderer.TemplateContext ctx = sourceExtractor.buildContext(entry, scope, window);
                if (ctx.banCount() < minBans || ctx.distinctApps() < minApps) {
                    continue;
                }
                String comment = templateRenderer.render(template, ctx);
                toQueue.add(new AbuseIpDbReportRecord()
                        .setPolicyId(policy.getId())
                        .setIp(scope.normalizedAddress())
                        .setSourceType(entry.sourceType())
                        .setSourceName(entry.sourceName())
                        .setCategoriesJson(categoriesJson)
                        .setComment(comment)
                        .setStatus("QUEUED")
                        .setCreatedAt(now));
                if (toQueue.size() >= 100) {
                    break;
                }
            }
            if (!toQueue.isEmpty()) {
                AbuseIpDbReportBatch batch = new AbuseIpDbReportBatch()
                        .setMode("AUTO_SINGLE")
                        .setPolicyId(policy.getId())
                        .setTriggerSource("policy:" + policy.getName())
                        .setDryRun(settings.reportDryRun())
                        .setStatus("COMPLETED")
                        .setTotalCount(toQueue.size())
                        .setSubmittedCount(0)
                        .setSkippedCount(0)
                        .setFailedCount(0)
                        .setCreatedAt(now)
                        .setFinishedAt(now);
                batchMapper.insert(batch);
                for (AbuseIpDbReportRecord rec : toQueue) {
                    rec.setBatchId(batch.getId());
                    recordMapper.insert(rec);
                }
            }
        }
    }

    // ---- Batch Queries & Retry ----

    public PageResult<BatchView> listBatches(int page, int size) {
        int current = Math.max(1, page);
        int effectiveSize = Math.max(1, Math.min(size, 100));
        Page<AbuseIpDbReportBatch> result = batchMapper.selectPage(
                Page.of(current, effectiveSize),
                new QueryWrapper<AbuseIpDbReportBatch>().orderByDesc("id")
        );
        return new PageResult<>(
                result.getRecords().stream().map(this::toBatchView).toList(),
                result.getCurrent(),
                result.getSize(),
                result.getTotal(),
                result.getPages()
        );
    }

    public PageResult<RecordView> listBatchRecords(long batchId, int page, int size, @Nullable String status) {
        int current = Math.max(1, page);
        int effectiveSize = Math.max(1, Math.min(size, 100));
        QueryWrapper<AbuseIpDbReportRecord> wrapper = new QueryWrapper<AbuseIpDbReportRecord>()
                .eq("batch_id", batchId)
                .orderByAsc("id");
        if (status != null && !status.isBlank()) {
            wrapper.eq("status", status.trim());
        }
        Page<AbuseIpDbReportRecord> result = recordMapper.selectPage(Page.of(current, effectiveSize), wrapper);
        return new PageResult<>(
                result.getRecords().stream().map(this::toRecordView).toList(),
                result.getCurrent(),
                result.getSize(),
                result.getTotal(),
                result.getPages()
        );
    }

    public BatchView retryFailedBatch(long batchId, @Nullable Long operatorId) throws BusinessException {
        AbuseIpDbReportBatch original = batchMapper.selectById(batchId);
        if (original == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Batch not found");
        }
        List<AbuseIpDbReportRecord> failed = recordMapper.selectList(
                new QueryWrapper<AbuseIpDbReportRecord>()
                        .eq("batch_id", batchId)
                        .eq("status", "FAILED")
                        .orderByAsc("id")
                        .last("LIMIT " + BULK_CHUNK_SIZE)
        );
        if (failed.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "This batch has no failed records to retry");
        }
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        ensureReportingReady(settings);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AbuseIpDbReportBatch retryBatch = new AbuseIpDbReportBatch()
                .setMode("MANUAL_BULK")
                .setPolicyId(original.getPolicyId())
                .setTriggerSource("retry:#" + batchId)
                .setDryRun(settings.reportDryRun())
                .setStatus("RUNNING")
                .setTotalCount(failed.size())
                .setSubmittedCount(0)
                .setSkippedCount(0)
                .setFailedCount(0)
                .setOperatorId(operatorId)
                .setCreatedAt(now);
        batchMapper.insert(retryBatch);

        List<AbuseIpDbReportRecord> cloned = new ArrayList<>();
        for (AbuseIpDbReportRecord rec : failed) {
            AbuseIpDbReportRecord copy = new AbuseIpDbReportRecord()
                    .setBatchId(retryBatch.getId())
                    .setPolicyId(rec.getPolicyId())
                    .setIp(rec.getIp())
                    .setSourceType(rec.getSourceType())
                    .setSourceName(rec.getSourceName())
                    .setCategoriesJson(rec.getCategoriesJson())
                    .setComment(rec.getComment())
                    .setStatus("QUEUED")
                    .setOperatorId(operatorId)
                    .setCreatedAt(now);
            cloned.add(copy);
        }

        if (settings.reportDryRun()) {
            for (AbuseIpDbReportRecord rec : cloned) {
                rec.setStatus("DRY_RUN");
                recordMapper.insert(rec);
            }
            retryBatch.setStatus("COMPLETED").setSubmittedCount(cloned.size()).setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC));
            batchMapper.updateById(retryBatch);
            return toBatchView(retryBatch);
        }

        String csv = buildBulkCsv(cloned, now);
        AbuseIpDbClient.BulkReportCallResult result = client.bulkReport(csv, settings.apiKey(), settings.timeoutMs());
        int submitted = result.success() ? cloned.size() : 0;
        int failedCount = result.success() ? 0 : cloned.size();
        for (AbuseIpDbReportRecord rec : cloned) {
            if (result.success()) {
                rec.setStatus("SUBMITTED").setReportedAt(now);
            } else {
                rec.setStatus("FAILED").setErrorSummary(result.errorSummary());
            }
            recordMapper.insert(rec);
        }
        retryBatch.setStatus(result.success() ? "COMPLETED" : "FAILED")
                .setSubmittedCount(submitted)
                .setFailedCount(failedCount)
                .setRateLimitRemaining(result.rateLimit() == null ? null : result.rateLimit().remaining())
                .setErrorSummary(result.success() ? null : result.errorSummary())
                .setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC));
        batchMapper.updateById(retryBatch);
        return toBatchView(retryBatch);
    }

    // ---- Internal Helpers ----

    private void executeBulkBatch(
            long batchId,
            @Nullable Long policyId,
            List<AbuseIpDbSourceExtractor.CandidateEntry> candidates,
            List<Integer> categories,
            String template,
            boolean ignoreCooldown,
            int banWindowHours,
            int minBanCount,
            int minDistinctApps,
            @Nullable Long operatorId,
            AbuseIpDbSettingsService.Settings settings,
            boolean enforceQuotaReserve,
            boolean extractCidrHits
    ) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime cooldownSince = now.minusHours(settings.reportCooldownHours());
        List<IPAddress> allowlist = settings.reportExcludeAllowlist() ? sourceExtractor.loadAllowlistBlocks() : List.of();
        String categoriesJson = writeCategories(categories);
        Set<String> seenIps = new LinkedHashSet<>();

        List<AbuseIpDbReportRecord> readyRecords = new ArrayList<>();
        int skipped = 0;
        int failed = 0;
        int submitted = 0;
        Integer remaining = null;
        String errorSummary = null;

        for (AbuseIpDbSourceExtractor.CandidateEntry entry : candidates) {
            IpScope scope;
            try {
                scope = IpScope.parse(entry.rawInput());
            } catch (BusinessException ignored) {
                skipped++;
                continue;
            }
            int hostPrefix = scope.version() == 4 ? 32 : 128;
            List<SingleCandidate> toEvaluate = new ArrayList<>();
            if (scope.prefixLength() != hostPrefix) {
                if (!extractCidrHits) {
                    recordMapper.insert(skippedRecord(batchId, policyId, scope.canonicalCidr(), entry, categoriesJson,
                            "SKIPPED_CIDR", "CIDR ranges are not expanded", operatorId, now));
                    skipped++;
                    continue;
                }
                if (!scope.globallyRoutable()) {
                    recordMapper.insert(skippedRecord(batchId, policyId, scope.canonicalCidr(), entry, categoriesJson,
                            "SKIPPED_NON_PUBLIC", "Non-public CIDR", operatorId, now));
                    skipped++;
                    continue;
                }
                int maxRemaining = Math.max(0, MAX_MANUAL_BULK_INPUT - seenIps.size());
                if (maxRemaining == 0) {
                    break;
                }
                List<String> hits = sourceExtractor.extractHitIpsInCidr(scope.canonicalCidr(), banWindowHours, maxRemaining);
                if (hits.isEmpty()) {
                    recordMapper.insert(skippedRecord(batchId, policyId, scope.canonicalCidr(), entry, categoriesJson,
                            "SKIPPED_CIDR", "No ban hits in CIDR within " + banWindowHours + "h window", operatorId, now));
                    skipped++;
                    continue;
                }
                for (String hitIp : hits) {
                    IpScope hitScope;
                    try {
                        hitScope = IpScope.parse(hitIp);
                    } catch (BusinessException ignored) {
                        continue;
                    }
                    AbuseIpDbSourceExtractor.CandidateEntry hitEntry = new AbuseIpDbSourceExtractor.CandidateEntry(
                            hitScope.normalizedAddress(),
                            entry.sourceType(),
                            entry.sourceName(),
                            entry.ruleName(),
                            entry.ruleCategory(),
                            entry.tagName(),
                            entry.tagCategory()
                    );
                    toEvaluate.add(new SingleCandidate(hitEntry, hitScope, null));
                }
            } else {
                toEvaluate.add(new SingleCandidate(entry, scope, null));
            }

            for (SingleCandidate candidate : toEvaluate) {
                AbuseIpDbSourceExtractor.CandidateEntry cEntry = candidate.entry();
                IpScope cScope = candidate.scope();
                if (!seenIps.add(cScope.normalizedAddress())) {
                    continue;
                }
                if (!cScope.globallyRoutable()) {
                    recordMapper.insert(skippedRecord(batchId, policyId, cScope.normalizedAddress(), cEntry, categoriesJson,
                            "SKIPPED_NON_PUBLIC", "Non-public address", operatorId, now));
                    skipped++;
                    continue;
                }
                if (!allowlist.isEmpty() && sourceExtractor.isAllowlisted(cScope, allowlist)) {
                    recordMapper.insert(skippedRecord(batchId, policyId, cScope.normalizedAddress(), cEntry, categoriesJson,
                            "SKIPPED_ALLOWLIST", "Matches BTN allowlist", operatorId, now));
                    skipped++;
                    continue;
                }
                if (!ignoreCooldown && recordMapper.countActiveSince(cScope.normalizedAddress(), cooldownSince) > 0) {
                    recordMapper.insert(skippedRecord(batchId, policyId, cScope.normalizedAddress(), cEntry, categoriesJson,
                            "SKIPPED_COOLDOWN", "Within cooldown window", operatorId, now));
                    skipped++;
                    continue;
                }
                AbuseIpDbTemplateRenderer.TemplateContext ctx = sourceExtractor.buildContext(cEntry, cScope, banWindowHours);
                if (ctx.banCount() < minBanCount || ctx.distinctApps() < minDistinctApps) {
                    recordMapper.insert(skippedRecord(batchId, policyId, cScope.normalizedAddress(), cEntry, categoriesJson,
                            "SKIPPED_THRESHOLD", "Below ban threshold", operatorId, now));
                    skipped++;
                    continue;
                }
                String comment = templateRenderer.render(template, ctx);
                readyRecords.add(new AbuseIpDbReportRecord()
                        .setBatchId(batchId)
                        .setPolicyId(policyId)
                        .setIp(cScope.normalizedAddress())
                        .setSourceType(cEntry.sourceType())
                        .setSourceName(cEntry.sourceName())
                        .setCategoriesJson(categoriesJson)
                        .setComment(comment)
                        .setStatus("QUEUED")
                        .setOperatorId(operatorId)
                        .setCreatedAt(now));
            }
        }

        for (int start = 0; start < readyRecords.size(); start += BULK_CHUNK_SIZE) {
            List<AbuseIpDbReportRecord> chunk = readyRecords.subList(start, Math.min(start + BULK_CHUNK_SIZE, readyRecords.size()));
            if (settings.reportDryRun()) {
                for (AbuseIpDbReportRecord rec : chunk) {
                    rec.setStatus("DRY_RUN");
                    recordMapper.insert(rec);
                }
                submitted += chunk.size();
                continue;
            }
            if (enforceQuotaReserve && isQuotaReserved(settings)) {
                for (AbuseIpDbReportRecord rec : chunk) {
                    rec.setStatus("SKIPPED_QUOTA").setErrorSummary("Quota reserve threshold reached");
                    recordMapper.insert(rec);
                }
                skipped += chunk.size();
                continue;
            }
            String csv = buildBulkCsv(chunk, now);
            AbuseIpDbClient.BulkReportCallResult result = client.bulkReport(csv, settings.apiKey(), settings.timeoutMs());
            if (result.rateLimit() != null) {
                remaining = result.rateLimit().remaining();
            }
            if (result.success()) {
                for (AbuseIpDbReportRecord rec : chunk) {
                    rec.setStatus("SUBMITTED").setReportedAt(now);
                    recordMapper.insert(rec);
                }
                submitted += chunk.size();
            } else {
                errorSummary = result.errorSummary();
                for (AbuseIpDbReportRecord rec : chunk) {
                    rec.setStatus("FAILED").setErrorSummary(errorSummary);
                    recordMapper.insert(rec);
                }
                failed += chunk.size();
            }
        }

        String batchStatus;
        if (failed > 0 && submitted == 0) {
            batchStatus = "FAILED";
        } else if (failed > 0) {
            batchStatus = "PARTIAL";
        } else {
            batchStatus = "COMPLETED";
        }

        AbuseIpDbReportBatch update = new AbuseIpDbReportBatch()
                .setId(batchId)
                .setStatus(batchStatus)
                .setTotalCount(submitted + skipped + failed)
                .setSubmittedCount(submitted)
                .setSkippedCount(skipped)
                .setFailedCount(failed)
                .setRateLimitRemaining(remaining)
                .setErrorSummary(errorSummary)
                .setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC));
        batchMapper.updateById(update);
    }

    static String buildBulkCsv(List<AbuseIpDbReportRecord> records, OffsetDateTime timestamp) {
        String ts = timestamp.withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        StringBuilder sb = new StringBuilder(records.size() * 128);
        sb.append("IP,Categories,ReportDate,Comment\r\n");
        for (AbuseIpDbReportRecord rec : records) {
            String categories = rec.getCategoriesJson() == null ? "19"
                    : rec.getCategoriesJson().replace("[", "").replace("]", "").replace(" ", "");
            sb.append(csvCell(rec.getIp())).append(',')
                    .append(csvCell(categories)).append(',')
                    .append(csvCell(ts)).append(',')
                    .append(csvCell(AbuseIpDbTemplateRenderer.sanitize(rec.getComment())))
                    .append("\r\n");
        }
        return sb.toString();
    }

    private static String csvCell(@Nullable String value) {
        String safe = value == null ? "" : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\r") || safe.contains("\n")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private AbuseIpDbReportRecord skippedRecord(
            long batchId,
            @Nullable Long policyId,
            String ip,
            AbuseIpDbSourceExtractor.CandidateEntry entry,
            String categoriesJson,
            String status,
            String reason,
            @Nullable Long operatorId,
            OffsetDateTime now
    ) {
        return new AbuseIpDbReportRecord()
                .setBatchId(batchId)
                .setPolicyId(policyId)
                .setIp(ip)
                .setSourceType(entry.sourceType())
                .setSourceName(entry.sourceName())
                .setCategoriesJson(categoriesJson)
                .setStatus(status)
                .setErrorSummary(reason)
                .setOperatorId(operatorId)
                .setCreatedAt(now);
    }

    private List<AbuseIpDbSourceExtractor.CandidateEntry> collectManualBulkCandidates(ManualBulkRequest request)
            throws BusinessException {
        String mode = request.inputMode() == null ? "MANUAL" : request.inputMode().trim().toUpperCase();
        if ("MANUAL".equals(mode)) {
            if (request.rawIps() == null || request.rawIps().isBlank()) {
                return List.of();
            }
            List<AbuseIpDbSourceExtractor.CandidateEntry> entries = new ArrayList<>();
            for (String token : request.rawIps().split("[\\r\\n,;\\s]+")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty()) {
                    entries.add(new AbuseIpDbSourceExtractor.CandidateEntry(
                            trimmed, "MANUAL", "Manual bulk input", "", "", "", ""
                    ));
                    if (entries.size() >= MAX_MANUAL_BULK_INPUT) {
                        break;
                    }
                }
            }
            return entries;
        }
        if (!VALID_SOURCE_TYPES.contains(mode)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Unsupported input mode: " + mode);
        }
        if (request.sourceKey() == null || request.sourceKey().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Source selection is required");
        }
        return sourceExtractor.extractFromSource(
                mode,
                request.sourceKey().trim(),
                request.includeUserTags(),
                request.includeSubscriptions(),
                MAX_MANUAL_BULK_INPUT
        );
    }

    private String resolveSingleComment(
            ManualSingleReportRequest request,
            IpScope scope,
            AbuseIpDbSettingsService.Settings settings
    ) {
        String rawTemplate = request.comment();
        if ((rawTemplate == null || rawTemplate.isBlank()) && request.templateId() != null) {
            AbuseIpDbReportTemplate tpl = templateMapper.selectById(request.templateId());
            if (tpl != null) {
                rawTemplate = tpl.getCommentTemplate();
            }
        }
        if (rawTemplate == null || rawTemplate.isBlank()) {
            rawTemplate = settings.defaultCommentTemplate();
        }
        if (rawTemplate.contains("{{")) {
            AbuseIpDbSourceExtractor.CandidateEntry entry = new AbuseIpDbSourceExtractor.CandidateEntry(
                    scope.normalizedAddress(), "MANUAL", "IP Query", "", "", "", ""
            );
            return templateRenderer.render(rawTemplate, sourceExtractor.buildContext(entry, scope, 24));
        }
        return AbuseIpDbTemplateRenderer.sanitize(rawTemplate);
    }

    private boolean isQuotaReserved(AbuseIpDbSettingsService.Settings settings) {
        AbuseIpDbClient.RateLimitSnapshot limit = client.currentRateLimit();
        return limit != null
                && limit.remaining() != null
                && limit.remaining() <= settings.quotaReserveThreshold();
    }

    private void ensureReportingReady(AbuseIpDbSettingsService.Settings settings) throws BusinessException {
        if (!settings.hasApiKey()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "AbuseIPDB API key is not configured");
        }
        if (!settings.reportEnabled()) {
            throw new BusinessException(HttpStatus.CONFLICT, "AbuseIPDB reporting is disabled in settings");
        }
    }

    private TemplateRequest validateTemplate(TemplateRequest request) throws BusinessException {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Template name is required");
        }
        List<Integer> categories = AbuseIpDbCategoryCatalog.normalize(request.categories());
        if (categories.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least one valid category is required");
        }
        String comment = request.commentTemplate() == null ? "" : request.commentTemplate().trim();
        if (comment.isEmpty() || comment.length() > AbuseIpDbTemplateRenderer.MAX_COMMENT_LENGTH) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Comment template must be between 1 and 1024 characters");
        }
        return new TemplateRequest(request.name().trim(), categories, comment, Math.max(0, request.sortOrder()));
    }

    private PolicyRequest validatePolicy(PolicyRequest request) throws BusinessException {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Policy name is required");
        }
        String sourceType = request.sourceType() == null ? "" : request.sourceType().trim().toUpperCase();
        if (!VALID_SOURCE_TYPES.contains(sourceType)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Unsupported source type");
        }
        if (request.sourceKey() == null || request.sourceKey().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Source target is required");
        }
        String submitMode = request.submitMode() == null ? "AUTO_BULK" : request.submitMode().trim().toUpperCase();
        if (!VALID_SUBMIT_MODES.contains(submitMode)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Unsupported submit mode");
        }
        List<Integer> categories = AbuseIpDbCategoryCatalog.normalize(request.categories());
        if (categories.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least one valid category is required");
        }
        String template = request.commentTemplate() == null || request.commentTemplate().isBlank()
                ? null
                : request.commentTemplate().trim();
        if (template != null && template.length() > AbuseIpDbTemplateRenderer.MAX_COMMENT_LENGTH) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Comment template must not exceed 1024 characters");
        }
        int windowHours = Math.max(1, Math.min(request.banWindowHours() <= 0 ? 24 : request.banWindowHours(), 720));
        return new PolicyRequest(
                request.name().trim(),
                request.enabled(),
                sourceType,
                request.sourceKey().trim(),
                submitMode,
                categories,
                template,
                Math.max(0, request.minBanCount()),
                Math.max(0, request.minDistinctApps()),
                windowHours,
                request.includeUserTags(),
                request.includeSubscriptions()
        );
    }

    private List<Integer> resolveCategories(@Nullable List<Integer> requested, AbuseIpDbSettingsService.Settings settings) {
        List<Integer> normalized = AbuseIpDbCategoryCatalog.normalize(requested);
        return normalized.isEmpty() ? settings.defaultCategories() : normalized;
    }

    private String writeCategories(List<Integer> categories) {
        try {
            return objectMapper.writeValueAsString(categories);
        } catch (Exception ignored) {
            return "[19]";
        }
    }

    private List<Integer> readCategories(@Nullable String json, List<Integer> fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            List<Integer> parsed = objectMapper.readValue(json, new TypeReference<>() {
            });
            List<Integer> normalized = AbuseIpDbCategoryCatalog.normalize(parsed);
            return normalized.isEmpty() ? fallback : normalized;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private record SingleCandidate(
            AbuseIpDbSourceExtractor.CandidateEntry entry,
            IpScope scope,
            @Nullable String readyReason
    ) {
    }

    private static void addPreviewItem(List<PreviewItem> items, PreviewItem item) {
        if (items.size() < PREVIEW_LIMIT) {
            items.add(item);
        }
    }

    private static String blankToDefault(@Nullable String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private SettingsView toSettingsView(AbuseIpDbSettingsService.Settings s) {
        return new SettingsView(
                s.hasApiKey(),
                s.queryEnabled(),
                s.maxAgeInDays(),
                s.cacheTtlSeconds(),
                s.timeoutMs(),
                s.reportEnabled(),
                s.reportDryRun(),
                s.reportCooldownHours(),
                s.reportExcludeAllowlist(),
                s.autoSingleEnabled(),
                s.autoSingleDailyCap(),
                s.autoBulkEnabled(),
                s.autoBulkCron(),
                s.quotaReserveThreshold(),
                s.defaultCategories(),
                s.defaultCommentTemplate(),
                client.currentRateLimit()
        );
    }

    private TemplateView toTemplateView(AbuseIpDbReportTemplate e) {
        return new TemplateView(
                e.getId(),
                e.getName(),
                readCategories(e.getCategoriesJson(), List.of(19)),
                e.getCommentTemplate(),
                e.getSortOrder() == null ? 0 : e.getSortOrder(),
                e.getCreatedAt(),
                e.getUpdatedAt()
        );
    }

    private PolicyView toPolicyView(AbuseIpDbReportPolicy e) {
        return new PolicyView(
                e.getId(),
                e.getName(),
                Boolean.TRUE.equals(e.getEnabled()),
                e.getSourceType(),
                e.getSourceKey(),
                e.getSubmitMode(),
                readCategories(e.getCategoriesJson(), List.of(19)),
                e.getCommentTemplate(),
                e.getMinBanCount() == null ? 0 : e.getMinBanCount(),
                e.getMinDistinctApps() == null ? 0 : e.getMinDistinctApps(),
                e.getBanWindowHours() == null ? 24 : e.getBanWindowHours(),
                Boolean.TRUE.equals(e.getIncludeUserTags()),
                Boolean.TRUE.equals(e.getIncludeSubscriptions()),
                e.getCreatedAt(),
                e.getUpdatedAt()
        );
    }

    private BatchView toBatchView(AbuseIpDbReportBatch b) {
        return new BatchView(
                b.getId(),
                b.getMode(),
                b.getPolicyId(),
                b.getTriggerSource(),
                Boolean.TRUE.equals(b.getDryRun()),
                b.getStatus(),
                b.getTotalCount() == null ? 0 : b.getTotalCount(),
                b.getSubmittedCount() == null ? 0 : b.getSubmittedCount(),
                b.getSkippedCount() == null ? 0 : b.getSkippedCount(),
                b.getFailedCount() == null ? 0 : b.getFailedCount(),
                b.getRateLimitRemaining(),
                b.getErrorSummary(),
                b.getOperatorId() == null ? null : String.valueOf(b.getOperatorId()),
                b.getCreatedAt(),
                b.getFinishedAt()
        );
    }

    private RecordView toRecordView(AbuseIpDbReportRecord r) {
        return new RecordView(
                r.getId(),
                r.getBatchId(),
                r.getPolicyId(),
                r.getIp(),
                r.getSourceType(),
                r.getSourceName(),
                readCategories(r.getCategoriesJson(), List.of(19)),
                r.getComment(),
                r.getStatus(),
                r.getErrorSummary(),
                r.getOperatorId() == null ? null : String.valueOf(r.getOperatorId()),
                r.getCreatedAt(),
                r.getReportedAt()
        );
    }
}
