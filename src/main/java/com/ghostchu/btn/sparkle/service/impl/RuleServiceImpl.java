package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.mapper.RuleMapper;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.google.common.hash.Hashing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
@Service
public class RuleServiceImpl extends ServiceImpl<RuleMapper, Rule> implements IRuleService, IPDenyListRuleProvider {

    @Override
    public @NotNull List<Rule> getRulesByType(@NotNull String type) {
        if (IRuleService.isTagType(type)) return baseMapper.activeTagRules(type);
        return this.baseMapper.selectList(IRuleService.activeRules()
                .eq("type", type));
    }

    @Override
    public void resolveTagNames(List<Rule> rules) {
        var references = rules.stream().filter(rule -> IRuleService.isTagType(rule.getType())).toList();
        if (references.isEmpty()) return;
        var ids = references.stream().map(Rule::getContent).distinct().collect(Collectors.joining(","));
        var names = baseMapper.tagNames(ids).stream()
                .collect(Collectors.toMap(RuleMapper.TagName::id, RuleMapper.TagName::name));
        references.forEach(rule -> rule.setTagName(names.get(rule.getContent())));
    }

    @Override
    public List<RuleMapper.TagHit> matchTagRules(List<String> addresses) {
        return addresses.isEmpty() ? List.of() : baseMapper.matchTagRules(String.join(",", addresses));
    }

    @Nullable
    public String getIpDenyList() {
        return manualIpList("ip_denylist");
    }

    @Override
    public String getVersion() {
        return Hashing.crc32c().hashString(getContent(), StandardCharsets.UTF_8).toString();
    }

    @Override
    public String getContent() {
        return getIpDenyList();
    }
}
