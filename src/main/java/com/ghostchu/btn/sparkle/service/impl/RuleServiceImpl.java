package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
        return this.baseMapper.selectList(new QueryWrapper<Rule>()
                .eq("type", type));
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
