package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.mapper.RuleMapper.TagHit;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Predicate;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface IRuleService extends IService<Rule> {

    // Existing ip_tag references retain their original denylist behavior.
    Map<String, String> TAG_TYPES = Map.of(
            "ip_denylist", "ip_tag",
            "ip_allowlist", "ip_tag_allowlist",
            "ip_permissivelist", "ip_tag_permissivelist");

    static boolean isTagType(String type) {
        return type != null && TAG_TYPES.containsValue(type);
    }

    static QueryWrapper<Rule> activeRules() {
        return new QueryWrapper<Rule>()
                .apply("(starts_at IS NULL OR starts_at <= statement_timestamp())")
                .apply("(ends_at IS NULL OR ends_at > statement_timestamp())");
    }

    static void validateWindow(OffsetDateTime start, OffsetDateTime end) {
        if (start != null && end != null && !start.isBefore(end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule end must be after its start");
        }
    }

    /** Only currently effective rules may be delivered or shown in rule previews. */
    @NotNull List<Rule> getRulesByType(@NotNull String type);

    void resolveTagNames(List<Rule> rules);

    List<TagHit> matchTagRules(List<String> addresses);

    /** PBH consumes a comment for one address only. Keep saved comments and ignore blank lines. */
    default String manualIpList(String type) {
        return manualIpList(type, ignored -> true, ignored -> true);
    }

    /**
     * Builds the manual IP list for the given type, optionally filtering manual rule categories
     * and IP tag categories.
     */
    default String manualIpList(
            String type,
            Predicate<String> manualCategoryFilter,
            Predicate<String> tagCategoryFilter
    ) {
        StringJoiner lines = new StringJoiner("\n");
        boolean tagsOnly = isTagType(type);
        List<Rule> manual = tagsOnly || "ip_allowlist".equals(type) ? List.of() : getRulesByType(type);
        for (Rule rule : manual) {
            if (manualCategoryFilter != null && !manualCategoryFilter.test(rule.getCategory())) {
                continue;
            }
            String comment = "# [Sparkle3 手动规则] " + rule.getCategory().replaceAll("\\R", " ");
            rule.getContent().lines().map(String::strip).filter(line -> !line.isEmpty()).forEach(line -> {
                if (!line.startsWith("#")) lines.add(comment);
                lines.add(line);
            });
        }
        String tagType = tagsOnly ? type : TAG_TYPES.get(type);
        if (tagType != null) {
            for (Rule tag : getRulesByType(tagType)) {
                if (tagCategoryFilter != null && !tagCategoryFilter.test(tag.getCategory())) {
                    continue;
                }
                String comment = "# [Sparkle3 IP标签] " + tag.getCategory().replaceAll("\\R", " ");
                tag.getContent().lines().filter(line -> !line.isBlank()).forEach(line -> lines.add(comment).add(line));
            }
        }
        return lines.toString();
    }
}
