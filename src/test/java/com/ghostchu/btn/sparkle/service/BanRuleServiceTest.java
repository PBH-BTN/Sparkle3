package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRuleModels.*;
import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewEntry;
import com.ghostchu.btn.sparkle.entity.Rule;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BanRuleServiceTest {
    private final IRuleService rules = mock(IRuleService.class);
    private final RulePreviewService preview = mock(RulePreviewService.class);
    private final BanRuleService service = new BanRuleService(rules, preview);
    private final Rule rule = new Rule().setType("ip_denylist").setId(12L)
            .setCategory("Example").setContent("# existing\n192.0.2.0/23\n2001:db8::1");
    private final List<String> networks = List.of("192.0.2.0/24", "2001:db8::/56");

    @Test
    void showsAllCoveringSourcesButNotIndividualHosts() {
        when(rules.getRulesByType("ip_denylist")).thenReturn(List.of(rule));
        when(preview.dynamicDenyEntries(true)).thenReturn(List.of(
                new RulePreviewEntry("concurrent-download", null, "# reason\n192.0.2.0/24\n2001:db8::/48")));
        var result = service.coverage(networks);
        assertEquals(List.of(new Choice("12", "Example")), result.choices());
        assertEquals(List.of(new Hit("manual", "Example"), new Hit("concurrent-download", null)),
                result.matches().get(networks.getFirst()));
        assertEquals(List.of(new Hit("concurrent-download", null)), result.matches().get(networks.getLast()));
    }

    @Test
    void appendsOnlyNewNetworksAndLocksTheDenyRule() {
        when(rules.getOne(any())).thenAnswer(call -> {
            QueryWrapper<Rule> query = call.getArgument(0);
            assertTrue(query.getSqlSegment().endsWith("FOR UPDATE"));
            assertTrue(query.getParamNameValuePairs().containsValue("ip_denylist"));
            return rule;
        });
        when(rules.updateById(rule)).thenReturn(true);
        String original = rule.getContent();
        assertEquals(1, service.append(12, networks).added());
        assertEquals(original + "\n2001:db8::/56", rule.getContent());
        assertEquals(0, service.append(12, networks).added());
        verify(rules).updateById(rule);
    }

    @Test
    void createsOneDenyRuleAndRejectsInvalidOrMissingTargets() {
        when(rules.save(any())).thenAnswer(call -> {
            Rule created = call.getArgument(0);
            assertEquals("ip_denylist", created.getType());
            assertEquals("192.0.2.0/24", created.getContent());
            created.setId(42L);
            return true;
        });
        assertEquals(new Added("42", 1), service.create(new NewRule("New", List.of("192.0.2.0/24", "192.0.2.0/24"))));
        assertThrows(ResponseStatusException.class, () -> service.append(1, networks));
        for (String invalid : List.of("192.0.2.1/24", "0.0.0.0/0", "2001:db8::/24", "192.0.2.0/24\n# text")) {
            assertThrows(ResponseStatusException.class, () -> service.create(new NewRule("New", List.of(invalid))));
        }
        verify(rules, times(1)).save(any());
    }
}
