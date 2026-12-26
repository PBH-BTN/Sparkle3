package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.*;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.google.common.net.InetAddresses;
import lombok.RequiredArgsConstructor;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Pattern;

import static org.springframework.http.HttpStatus.*;

@Service
public class IpTagService {
    public static final String AUTO_APPROVE_THRESHOLD_KEY = "sparkle.ip-tags.auto-approve-threshold";
    public static final String USER_TAG_EXPIRE_MS_KEY = "sparkle.ip-tags.user-tag-expire-ms";
    private static final int DEFAULT_AUTO_APPROVE_THRESHOLD = 3;
    private static final long DEFAULT_USER_TAG_EXPIRE_MS = 0L;
    private static final Pattern PREFIX = Pattern.compile("0|[1-9][0-9]{0,2}");
    private static final Pattern COLOR = Pattern.compile("#[a-fA-F0-9]{6}");
    private static final Pattern ICON = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private final IpTagMapper mapper;
    private final IpTagCache cache;
    private final ApplicationEventPublisher events;
    private final DatabaseConfigService config;
    @Autowired(required = false)
    private RuleSnapshotCache ruleSnapshotCache;
    @Autowired(required = false)
    private ReadOnlyIpTagRegistry readOnlyIpTagRegistry;

    @org.springframework.beans.factory.annotation.Autowired
    public IpTagService(IpTagMapper mapper, IpTagCache cache, ApplicationEventPublisher events, DatabaseConfigService config) {
        this.mapper = mapper;
        this.cache = cache;
        this.events = events;
        this.config = config;
    }

    public IpTagService(IpTagMapper mapper, IpTagCache cache, ApplicationEventPublisher events) {
        this(mapper, cache, events, null);
    }

    public record RefreshRequested(long tagId) {}

    @Transactional(readOnly = true)
    public void refresh(long id) {
        if (!mapper.subscribed(id)) throw new ResponseStatusException(NOT_FOUND);
        events.publishEvent(new RefreshRequested(id));
    }

    public Map<String, List<IpTag>> lookup(Collection<String> addresses) {
        var result = new LinkedHashMap<String, List<IpTag>>();
        var distinct = addresses.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) return result;
        String generation = cache.currentGeneration();
        var cached = generation == null ? Map.<String, List<IpTag>>of() : cache.read(distinct, generation);
        var missing = distinct.stream().filter(address -> !cached.containsKey(address)).toList();
        if (!missing.isEmpty()) {
            for (var match : mapper.lookup(String.join(",", missing))) {
                result.computeIfAbsent(match.address(), ignored -> new ArrayList<>())
                        .add(new IpTag(match.name(), match.color(), match.icon()));
            }
            if (generation != null) {
                cache.write(missing, result, generation);
            }
        }
        cached.forEach((address, tags) -> {
            if (!tags.isEmpty()) result.put(address, new ArrayList<>(tags));
        });
        if (readOnlyIpTagRegistry != null) {
            var readOnlyMatches = readOnlyIpTagRegistry.lookup(distinct);
            readOnlyMatches.forEach((address, readOnlyTags) -> {
                if (readOnlyTags == null || readOnlyTags.isEmpty()) return;
                List<IpTag> bucket = result.computeIfAbsent(address, ignored -> new ArrayList<>());
                for (var rt : readOnlyTags) {
                    boolean duplicate = bucket.stream().anyMatch(existing -> Objects.equals(existing.name(), rt.name()));
                    if (!duplicate) {
                        bucket.add(new IpTag(rt.name(), rt.color(), rt.icon()));
                    }
                }
            });
        }
        return result;
    }

    /**
     * Looks up both full-coverage tags ({@code partial = false}) and partial-coverage tags
     * ({@code partial = true}, where tagged IPs/sub-CIDRs are strictly inside the queried CIDR).
     * Full-coverage tags are always ordered before partial-coverage tags.
     */
    public Map<String, List<IpTag>> lookupOverlapping(Collection<String> addresses) {
        var result = new LinkedHashMap<String, List<IpTag>>();
        var distinct = addresses.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) return result;
        for (var match : mapper.lookupOverlapping(String.join(",", distinct))) {
            result.computeIfAbsent(match.address(), ignored -> new ArrayList<>())
                    .add(new IpTag(match.name(), match.color(), match.icon(), match.partial()));
        }
        if (readOnlyIpTagRegistry != null) {
            var readOnlyMatches = readOnlyIpTagRegistry.lookup(distinct);
            readOnlyMatches.forEach((address, readOnlyTags) -> {
                if (readOnlyTags == null || readOnlyTags.isEmpty()) return;
                List<IpTag> bucket = result.computeIfAbsent(address, ignored -> new ArrayList<>());
                for (var rt : readOnlyTags) {
                    boolean duplicate = bucket.stream().anyMatch(existing -> Objects.equals(existing.name(), rt.name()));
                    if (!duplicate) {
                        bucket.add(new IpTag(rt.name(), rt.color(), rt.icon(), false));
                    }
                }
            });
        }
        result.values().forEach(tags -> tags.sort(Comparator.comparing(IpTag::partial)));
        return result;
    }

    public List<ReadOnlyTagProviderInfo> listReadOnlyProviders() {
        if (readOnlyIpTagRegistry == null) {
            return List.of();
        }
        return readOnlyIpTagRegistry.listProviders().stream()
                .map(p -> new ReadOnlyTagProviderInfo(
                        p.providerId(),
                        p.pluginId(),
                        p.categoryName(),
                        p.name(),
                        p.color(),
                        p.icon(),
                        p.enabled(),
                        p.entryCount(),
                        p.updatedAt()
                ))
                .toList();
    }

    public TagList list(int page, Set<Long> refreshing) {
        return list(page, null, refreshing);
    }

    public TagList list(int page, Long categoryId, Set<Long> refreshing) {
        if (page < 1) throw new ResponseStatusException(BAD_REQUEST);
        if (categoryId != null && categoryId < 0) throw new ResponseStatusException(BAD_REQUEST);
        var tags = mapper.list((page - 1L) * 100, categoryId);
        return new TagList(tags, mapper.count(categoryId), tags.stream().map(TagInfo::id).filter(refreshing::contains).toList());
    }

    @Transactional
    public TagDetail detail(long id) {
        var info = mapper.find(id);
        if (info == null) throw new ResponseStatusException(NOT_FOUND);
        var sources = mapper.summaries(id).stream()
                .map(source -> new Subscription(
                        source.id(),
                        IpTagSubscriptions.displayHost(source.url()),
                        source.total(),
                        IpTagSubscriptions.isAsnSource(source.url()) ? "asn" : "url"))
                .toList();
        return new TagDetail(info.name(), info.color(), mapper.members(id), info.revision(), sources, info.categoryId(), info.icon());
    }

    @Transactional
    public void save(Long id, TagEdit edit) {
        String name = normalizeName(edit.name());
        String icon = normalizeIcon(edit.icon());
        Long categoryId = normalizeCategoryId(edit.categoryId());
        if (edit.color() == null || !COLOR.matcher(edit.color()).matches()) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        if (categoryId != null && !mapper.categoryExists(categoryId)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        var values = validate(edit.networks());
        try {
            if (id == null) {
                id = mapper.create(name, edit.color(), categoryId, icon);
            } else {
                if (edit.revision() == null || mapper.replace(id, name, edit.color(), categoryId, icon, edit.revision()) == 0) {
                    throw new ResponseStatusException(CONFLICT);
                }
                mapper.clear(id);
            }
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
        insert(id, values);
        if (edit.keepSubscriptions() != null) {
            for (var source : mapper.sources(id)) {
                if (!edit.keepSubscriptions().contains(source.id())) mapper.unsubscribe(id, source.id());
            }
        }
        if (edit.subscriptionUrls() != null) {
            for (String url : edit.subscriptionUrls()) mapper.subscribe(id, IpTagSubscriptions.normalize(url));
        }
        if (edit.subscriptionAsns() != null) {
            for (String asn : edit.subscriptionAsns()) mapper.subscribe(id, IpTagSubscriptions.normalizeAsn(asn));
        }
        boolean subscribed = mapper.subscribed(id);
        mapper.updateStats(id, !subscribed);
        evictTagCache();
        evictRuleSnapshots();
        if (subscribed) events.publishEvent(new RefreshRequested(id));
    }

    @Transactional
    public void replaceSource(long id, List<String> networks) {
        var values = validate(networks);
        if (values.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Empty valid address list");
        Long tagId = mapper.lockSourceTag(id);
        if (tagId == null || mapper.lockSource(id) == null) return;
        mapper.clearSource(id);
        for (int i = 0; i < values.size(); i += 500) {
            mapper.importMembers(id, String.join(",", values.subList(i, Math.min(i + 500, values.size()))));
        }
        mapper.updateStats(tagId, true);
        evictTagCache();
        evictRuleSnapshots();
    }

    @Transactional
    public void append(long id, List<String> networks) {
        var values = validate(networks);
        if (values.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Empty valid address list");
        if (mapper.lockForAppend(id) == 0) throw new ResponseStatusException(NOT_FOUND);
        insert(id, values);
        mapper.updateStats(id, true);
        evictTagCache();
        evictRuleSnapshots();
    }

    private void insert(long id, List<String> values) {
        for (int i = 0; i < values.size(); i += 500) {
            mapper.append(id, String.join(",", values.subList(i, Math.min(i + 500, values.size()))));
        }
    }

    private List<String> validate(List<String> networks) {
        if (networks == null) throw new ResponseStatusException(BAD_REQUEST, "Address list is null");
        var values = new LinkedHashSet<String>();
        for (String input : networks) {
            String value = Objects.toString(input, "").strip();
            int slash = value.indexOf('/');
            String host = slash < 0 ? value : value.substring(0, slash);
            if (value.length() > 50 || host.contains("%") || !InetAddresses.isInetAddress(host)) {
                throw new ResponseStatusException(BAD_REQUEST, "Invalid IP/CIDR entry");
            }
            if (slash >= 0) {
                String prefix = value.substring(slash + 1);
                if (!PREFIX.matcher(prefix).matches() || Integer.parseInt(prefix) > (host.contains(":") ? 128 : 32)) {
                    throw new ResponseStatusException(BAD_REQUEST, "Invalid CIDR prefix");
                }
            }
            values.add(value);
        }
        return List.copyOf(values);
    }

    @Transactional
    public void delete(long id, long revision) {
        if (mapper.delete(id, revision) == 0) throw new ResponseStatusException(CONFLICT);
        evictTagCache();
        evictRuleSnapshots();
    }

    public List<TagCategory> listCategories() {
        return mapper.listCategories();
    }

    @Transactional
    public TagCategory createCategory(TagCategoryEdit edit) {
        if (edit == null) throw new ResponseStatusException(BAD_REQUEST);
        String name = normalizeName(edit.name());
        String icon = normalizeIcon(edit.icon());
        try {
            long id = mapper.createCategory(name, icon);
            return new TagCategory(id, name, icon, 0);
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
    }

    @Transactional
    public void updateCategory(long id, TagCategoryEdit edit) {
        if (edit == null) throw new ResponseStatusException(BAD_REQUEST);
        String name = normalizeName(edit.name());
        String icon = normalizeIcon(edit.icon());
        try {
            if (mapper.updateCategory(id, name, icon) == 0) {
                throw new ResponseStatusException(NOT_FOUND);
            }
            evictTagCache();
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
    }

    @Transactional
    public void deleteCategory(long id) {
        try {
            if (mapper.deleteCategory(id) == 0) {
                throw new ResponseStatusException(NOT_FOUND);
            }
            evictTagCache();
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
    }

    @Transactional
    public void batchMove(BatchMove request) {
        if (request == null) throw new ResponseStatusException(BAD_REQUEST);
        var ids = validateBatchIds(request.ids());
        Long categoryId = normalizeCategoryId(request.categoryId());
        if (categoryId != null && !mapper.categoryExists(categoryId)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        try {
            mapper.batchMove(ids, categoryId);
            evictTagCache();
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
    }

    @Transactional
    public void batchDelete(BatchDelete request) {
        if (request == null) throw new ResponseStatusException(BAD_REQUEST);
        var ids = validateBatchIds(request.ids());
        mapper.batchDelete(ids);
        evictTagCache();
        evictRuleSnapshots();
    }

    public List<UserTagOption> listApprovedOptions() {
        return mapper.listApprovedOptions();
    }

    public TagSettings getSettings() {
        if (config == null) {
            return new TagSettings(DEFAULT_AUTO_APPROVE_THRESHOLD, DEFAULT_USER_TAG_EXPIRE_MS);
        }
        var raw = config.getRawValues(List.of(AUTO_APPROVE_THRESHOLD_KEY, USER_TAG_EXPIRE_MS_KEY));
        int threshold = parseNonNegativeInt(raw.get(AUTO_APPROVE_THRESHOLD_KEY), DEFAULT_AUTO_APPROVE_THRESHOLD);
        long expireMs = parseNonNegativeLong(raw.get(USER_TAG_EXPIRE_MS_KEY), DEFAULT_USER_TAG_EXPIRE_MS);
        return new TagSettings(threshold, expireMs);
    }

    public TagSettings updateSettings(TagSettings settings, Long operatorId) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        if (settings == null || settings.autoApproveThreshold() < 0 || settings.userTagExpireMs() < 0) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        config.update(AUTO_APPROVE_THRESHOLD_KEY, String.valueOf(settings.autoApproveThreshold()), operatorId);
        config.update(USER_TAG_EXPIRE_MS_KEY, String.valueOf(settings.userTagExpireMs()), operatorId);
        return settings;
    }

    @Transactional
    public UserTagSubmitResult submitUserTag(long userId, UserTagSubmit request) {
        if (request == null) throw new ResponseStatusException(BAD_REQUEST);
        var values = validate(request.networks());
        if (values.isEmpty() || values.size() > 100) throw new ResponseStatusException(BAD_REQUEST);

        long tagId;
        boolean tagApproved;
        if (request.tagId() != null) {
            var ref = mapper.findTagRef(request.tagId());
            if (ref == null || !ref.approved()) throw new ResponseStatusException(NOT_FOUND);
            tagId = ref.id();
            tagApproved = true;
        } else {
            String name = normalizeName(request.newTagName());
            String color = (request.newTagColor() == null || request.newTagColor().isBlank()) ? "#165DFF" : request.newTagColor().strip();
            if (!COLOR.matcher(color).matches()) throw new ResponseStatusException(BAD_REQUEST);
            Long categoryId = normalizeCategoryId(request.categoryId());
            if (categoryId != null && !mapper.categoryExists(categoryId)) throw new ResponseStatusException(BAD_REQUEST);
            String icon = normalizeIcon(request.icon());

            var existing = mapper.findByCategoryAndName(categoryId, name);
            if (existing != null) {
                tagId = existing.id();
                tagApproved = existing.approved();
            } else {
                try {
                    tagId = mapper.createUnapproved(name, color, categoryId, icon);
                    tagApproved = false;
                } catch (org.springframework.dao.DuplicateKeyException duplicate) {
                    var raced = mapper.findByCategoryAndName(categoryId, name);
                    if (raced == null) throw new ResponseStatusException(CONFLICT);
                    tagId = raced.id();
                    tagApproved = raced.approved();
                }
            }
        }

        var settings = getSettings();
        java.time.OffsetDateTime expiresAt = settings.userTagExpireMs() > 0
                ? java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).plus(java.time.Duration.ofMillis(settings.userTagExpireMs()))
                : null;

        int autoApproved = 0;
        for (String subnet : values) {
            mapper.insertUserSubmission(tagId, subnet, userId, expiresAt);
            if (tagApproved && settings.autoApproveThreshold() > 0) {
                long supporters = mapper.countActiveSupporters(tagId, subnet);
                if (supporters >= settings.autoApproveThreshold()) {
                    mapper.appendMemberWithExpiry(tagId, subnet, expiresAt);
                    mapper.approveSubmissionsForPair(tagId, subnet, null);
                    autoApproved++;
                }
            }
        }
        if (autoApproved > 0) {
            mapper.updateStats(tagId, true);
            evictTagCache();
            evictRuleSnapshots();
        }
        return new UserTagSubmitResult(tagId, tagApproved, values.size(), autoApproved);
    }

    public UserTagSubmissionList listSubmissions(int page, String status) {
        if (page < 1) throw new ResponseStatusException(BAD_REQUEST);
        String normalizedStatus = (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status))
                ? null : status.strip().toUpperCase(Locale.ROOT);
        if (normalizedStatus != null && !Set.of("PENDING", "APPROVED", "REJECTED").contains(normalizedStatus)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        var records = mapper.listSubmissions(normalizedStatus, (page - 1L) * 100);
        return new UserTagSubmissionList(records, mapper.countSubmissions(normalizedStatus));
    }

    @Transactional
    public void approveSubmissions(List<Long> rawIds, Long reviewerId) {
        var ids = validateBatchIds(rawIds);
        var rows = mapper.findSubmissionsByIds(ids);
        var touchedTagIds = new LinkedHashSet<Long>();
        for (var row : rows) {
            if (!"PENDING".equals(row.status())) continue;
            if (!row.tagApproved()) {
                mapper.approveTag(row.tagId());
            }
            mapper.appendMemberWithExpiry(row.tagId(), row.subnet(), row.expiresAt());
            mapper.approveSubmissionsForPair(row.tagId(), row.subnet(), reviewerId);
            touchedTagIds.add(row.tagId());
        }
        for (long tagId : touchedTagIds) {
            mapper.updateStats(tagId, true);
        }
        if (!touchedTagIds.isEmpty()) {
            evictTagCache();
            evictRuleSnapshots();
        }
    }

    @Transactional
    public void rejectSubmissions(List<Long> rawIds, Long reviewerId) {
        var ids = validateBatchIds(rawIds);
        mapper.rejectSubmissions(ids, reviewerId);
    }

    private int parseNonNegativeInt(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            int parsed = Integer.parseInt(value.strip());
            return Math.max(0, parsed);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private long parseNonNegativeLong(String value, long fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            long parsed = Long.parseLong(value.strip());
            return Math.max(0L, parsed);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String normalizeName(String raw) {
        String name = Objects.toString(raw, "").strip();
        if (name.isEmpty() || name.length() > 64 || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return name;
    }

    private String normalizeIcon(String raw) {
        if (raw == null) return null;
        String icon = raw.strip();
        if (icon.isEmpty()) return null;
        if (!ICON.matcher(icon).matches()) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return icon;
    }

    private Long normalizeCategoryId(Long categoryId) {
        if (categoryId == null || categoryId == 0L) return null;
        if (categoryId < 0L) throw new ResponseStatusException(BAD_REQUEST);
        return categoryId;
    }

    private List<Long> validateBatchIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) throw new ResponseStatusException(BAD_REQUEST);
        var ids = rawIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty() || ids.size() > 500 || ids.stream().anyMatch(id -> id <= 0)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return ids;
    }

    private void evictTagCache() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cache.evictAll();
                }
            });
        } else {
            cache.evictAll();
        }
    }

    private void evictRuleSnapshots() {
        if (ruleSnapshotCache != null) {
            ruleSnapshotCache.evictAll();
        }
    }
}
