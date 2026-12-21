package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.entity.Rule;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.StringJoiner;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface IRuleService extends IService<Rule> {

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

    /** PBH consumes a comment for one address only. Keep saved comments and ignore blank lines. */
    default String manualIpList(String type) {
        StringJoiner lines = new StringJoiner("\n");
        for (Rule rule : getRulesByType(type)) {
            String comment = "# [Sparkle3 手动规则] " + rule.getCategory().replaceAll("\\R", " ");
            rule.getContent().lines().map(String::strip).filter(line -> !line.isEmpty()).forEach(line -> {
                if (!line.startsWith("#")) lines.add(comment);
                lines.add(line);
            });
        }
        return lines.toString();
    }
}
