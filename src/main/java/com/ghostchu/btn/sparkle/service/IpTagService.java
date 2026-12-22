package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.*;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.google.common.net.InetAddresses;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Pattern;

import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class IpTagService {
    private static final Pattern PREFIX = Pattern.compile("0|[1-9][0-9]{0,2}");
    private static final Pattern COLOR = Pattern.compile("#[a-fA-F0-9]{6}");
    private static final Pattern ICON = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private final IpTagMapper mapper;
    private final IpTagCache cache;
    private final ApplicationEventPublisher events;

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
        var cached = cache.read(distinct);
        var missing = distinct.stream().filter(address -> !cached.containsKey(address)).toList();
        if (!missing.isEmpty()) {
            for (var match : mapper.lookup(String.join(",", missing))) {
                result.computeIfAbsent(match.address(), ignored -> new ArrayList<>())
                        .add(new IpTag(match.name(), match.color(), match.icon()));
            }
            cache.write(missing, result);
        }
        cached.forEach((address, tags) -> {
            if (!tags.isEmpty()) result.put(address, tags);
        });
        return result;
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
        if (subscribed) events.publishEvent(new RefreshRequested(id));
    }

    @Transactional
    public void replaceSource(long id, List<String> networks) {
        var values = validate(networks);
        if (values.isEmpty()) throw new ResponseStatusException(BAD_REQUEST);
        Long tagId = mapper.lockSourceTag(id);
        if (tagId == null || mapper.lockSource(id) == null) return;
        mapper.clearSource(id);
        for (int i = 0; i < values.size(); i += 500) {
            mapper.importMembers(id, String.join(",", values.subList(i, Math.min(i + 500, values.size()))));
        }
        mapper.updateStats(tagId, true);
    }

    @Transactional
    public void append(long id, List<String> networks) {
        var values = validate(networks);
        if (values.isEmpty()) throw new ResponseStatusException(BAD_REQUEST);
        if (mapper.lockForAppend(id) == 0) throw new ResponseStatusException(NOT_FOUND);
        insert(id, values);
        mapper.updateStats(id, true);
    }

    private void insert(long id, List<String> values) {
        for (int i = 0; i < values.size(); i += 500) {
            mapper.append(id, String.join(",", values.subList(i, Math.min(i + 500, values.size()))));
        }
    }

    private List<String> validate(List<String> networks) {
        if (networks == null) throw new ResponseStatusException(BAD_REQUEST);
        var values = new LinkedHashSet<String>();
        for (String input : networks) {
            String value = Objects.toString(input, "").strip();
            int slash = value.indexOf('/');
            String host = slash < 0 ? value : value.substring(0, slash);
            if (value.length() > 50 || host.contains("%") || !InetAddresses.isInetAddress(host)) {
                throw new ResponseStatusException(BAD_REQUEST);
            }
            if (slash >= 0) {
                String prefix = value.substring(slash + 1);
                if (!PREFIX.matcher(prefix).matches() || Integer.parseInt(prefix) > (host.contains(":") ? 128 : 32)) {
                    throw new ResponseStatusException(BAD_REQUEST);
                }
            }
            values.add(value);
        }
        return List.copyOf(values);
    }

    @Transactional
    public void delete(long id, long revision) {
        if (mapper.delete(id, revision) == 0) throw new ResponseStatusException(CONFLICT);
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
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(CONFLICT);
        }
    }

    @Transactional
    public void batchDelete(BatchDelete request) {
        if (request == null) throw new ResponseStatusException(BAD_REQUEST);
        var ids = validateBatchIds(request.ids());
        mapper.batchDelete(ids);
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
}
