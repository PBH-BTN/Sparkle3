package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Classifier;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Preview;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Rule;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class BtClassifierService {
    public static final String DISCARDED_TAG = "*DISCARDED*";
    static final String KEY = "sparkle.bt-extensions.classifier";
    private static final Classifier OFF = new Classifier(false, List.of(), List.of());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long MIB = 1L << 20;
    private final DatabaseConfigService config;
    private final BtExtensionMapper mapper;

    public Classifier read() throws BusinessException {
        String raw = config.getRawValues(List.of(KEY)).get(KEY);
        String override = config.getExternalOverride(KEY, raw);
        if (override != null) raw = override;
        return raw == null ? OFF : parse(raw);
    }

    public Classifier save(Classifier value, Long operator) throws BusinessException {
        validate(value);
        config.update(KEY, JSON.writeValueAsString(value), operator);
        return value;
    }

    static Classifier parse(String raw) throws BusinessException {
        if (raw.length() > 65536) throw invalid();
        try {
            Classifier value = JSON.readValue(raw, Classifier.class);
            validate(value);
            return value;
        } catch (tools.jackson.core.JacksonException e) {
            throw invalid();
        }
    }

    private static void validate(Classifier value) throws BusinessException {
        if (value == null || !validList(value.tags(), 64, 40) || value.rules() == null
                || value.rules().size() > 100) throw invalid();
        var tags = new HashSet<>(value.tags());
        tags.add(DISCARDED_TAG);
        for (Rule r : value.rules()) {
            if (r == null || !validList(r.tags(), 64, 40) || !tags.containsAll(r.tags())
                    || !validList(r.any(), 32, 100) || !validList(r.all(), 32, 100)
                    || !validList(r.exclude(), 32, 100) || !validList(r.extensions(), 32, 32)
                    || r.extensions().stream().anyMatch(x -> x.startsWith("."))
                    || (r.minMiB() != null && r.minMiB() < 0)
                    || (r.maxMiB() != null && (r.maxMiB() < 1 || r.minMiB() != null && r.minMiB() > r.maxMiB()))
                    || (r.any().isEmpty() && r.all().isEmpty() && r.extensions().isEmpty()
                        && r.exclude().isEmpty() && r.minMiB() == null && r.maxMiB() == null)) throw invalid();
        }
    }

    private static boolean validList(List<String> items, int count, int length) {
        return items != null && items.size() <= count && new HashSet<>(items).size() == items.size()
                && items.stream().allMatch(s -> s != null && !s.isBlank() && s.length() <= length
                && s.equals(s.strip()) && s.chars().noneMatch(Character::isISOControl));
    }

    private static BusinessException invalid() {
        return new BusinessException(HttpStatus.BAD_REQUEST, "Check the tags, conditions and size range.");
    }

    public List<String> preview(Preview preview) throws BusinessException {
        validate(preview.classifier());
        if (preview.name() == null || preview.name().isBlank() || preview.name().length() > 1024
                || preview.sizeMiB() < 0) throw invalid();
        return new Policy(preview.classifier()).match(preview.name().strip(), preview.sizeMiB() * MIB);
    }

    public List<String> lookup(long id) {
        String tags = mapper.classifiedTags(id);
        return tags == null ? List.of() : List.of(JSON.readValue(tags, String[].class));
    }

    Policy forImport() {
        try {
            return new Policy(read());
        } catch (BusinessException e) {
            log.warn("Invalid BT classifier settings, skipping classification");
            return new Policy(OFF);
        }
    }

    // Normalize the rules once per catalog, outside the SQLite row loop.
    record Policy(boolean enabled, List<Rule> rules) {
        Policy(Classifier classifier) {
            this(classifier.enabled(), classifier.rules().stream().filter(Rule::enabled)
                    .map(r -> new Rule(true, lower(r.any()), lower(r.all()), lower(r.exclude()),
                            lower(r.extensions()).stream().map(x -> "." + x).toList(),
                            r.minMiB(), r.maxMiB(), r.tags(), r.stop())).toList());
        }

        private static List<String> lower(List<String> terms) {
            return terms.stream().map(x -> x.toLowerCase(Locale.ROOT)).toList();
        }

        record Classification(boolean discarded, String tagsJson) {}

        Classification classifyForImport(String name, long size) {
            if (!enabled) return new Classification(false, null);
            List<String> matched = match(name, size);
            if (matched.contains(DISCARDED_TAG)) return new Classification(true, null);
            return new Classification(false, JSON.writeValueAsString(matched));
        }

        String tagsForImport(String name, long size) {
            var result = classifyForImport(name, size);
            return result.discarded() ? null : result.tagsJson();
        }

        List<String> match(String name, long size) {
            String lower = name.toLowerCase(Locale.ROOT);
            var tags = new LinkedHashSet<String>();
            for (Rule r : rules) {
                if (r.minMiB() != null && size < r.minMiB() * MIB
                        || r.maxMiB() != null && size > r.maxMiB() * MIB) continue;
                if (!r.any().isEmpty() && r.any().stream().noneMatch(lower::contains)) continue;
                if (!r.all().stream().allMatch(lower::contains)) continue;
                if (r.exclude().stream().anyMatch(lower::contains)) continue;
                if (!r.extensions().isEmpty() && r.extensions().stream().noneMatch(lower::endsWith)) continue;
                tags.addAll(r.tags());
                if (r.stop()) break;
            }
            return List.copyOf(tags);
        }
    }
}
