package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.google.common.hash.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ManualIpPermissiveListRuleProvider implements IPPermissiveListRuleProvider {
    private final IRuleService ruleService;

    @Override
    public String getVersion() {
        return Hashing.crc32c().hashString(getContent(), StandardCharsets.UTF_8).toString();
    }

    @Override
    public String getContent() {
        return ruleService.getRulesByType("ip_permissivelist").stream()
                .map(rule -> "# [Sparkle3 手动规则] " + rule.getCategory() + "\n" + rule.getContent())
                .collect(Collectors.joining("\n"));
    }
}
