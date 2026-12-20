package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.entity.Rule;
import org.jetbrains.annotations.NotNull;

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
