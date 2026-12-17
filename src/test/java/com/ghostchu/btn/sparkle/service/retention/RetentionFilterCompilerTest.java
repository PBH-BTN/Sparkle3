package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.ConditionOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.LogicOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RetentionFilterCompilerTest {

    @Test
    void compilesEmptyRootAsMatchAll() {
        var compiled = RetentionFilterCompiler.compile(TargetType.BAN_HISTORY, FilterNode.matchAll());
        assertTrue(compiled.matchAll());
        assertFalse(compiled.matchNone());
        assertEquals("TRUE", compiled.sql());
        assertTrue(compiled.parameters().isEmpty());
    }

    @Test
    void compilesNestedAndOrExpressionForBanHistoryWithEscapedLikeParameters() {
        var expr = FilterNode.group(LogicOperator.AND, List.of(
                FilterNode.condition("module_name", ConditionOperator.EQUALS, "ProgressCheatBlocker", true),
                FilterNode.group(LogicOperator.OR, List.of(
                        FilterNode.condition("peer_id", ConditionOperator.PREFIX, "-XL0012_", false),
                        FilterNode.condition("peer_client_name", ConditionOperator.CONTAINS, "100%!bad", false),
                        FilterNode.condition("rule", ConditionOperator.NOT_CONTAINS, "keep", false)
                ))
        ));

        var compiled = RetentionFilterCompiler.compile(TargetType.BAN_HISTORY, expr);
        assertFalse(compiled.matchAll());
        assertEquals(
                "((module_name = ?) AND ((peer_id ILIKE ? ESCAPE '!') OR (peer_client_name ILIKE ? ESCAPE '!') OR (rule IS NULL OR rule NOT ILIKE ? ESCAPE '!')))",
                compiled.sql()
        );
        assertEquals(
                List.of("ProgressCheatBlocker", "-XL0012!_%", "%100!%!!bad%", "%keep%"),
                compiled.parameters()
        );
    }

    @Test
    void compilesSwarmTextAndNumericTrafficConditions() {
        var expr = FilterNode.group(LogicOperator.AND, List.of(
                FilterNode.condition("peer_id", ConditionOperator.IS_NOT_EMPTY, null, null),
                FilterNode.condition("peer_client_name", ConditionOperator.EQUALS, "qBittorrent", false),
                FilterNode.condition("to_peer_traffic", ConditionOperator.LESS_THAN_OR_EQUAL, "0", null),
                FilterNode.condition("from_peer_traffic", ConditionOperator.GREATER_THAN, "1048576", null),
                FilterNode.condition("to_peer_traffic_offset", ConditionOperator.EQUALS, "0", null),
                FilterNode.condition("from_peer_traffic_offset", ConditionOperator.NOT_EQUALS, "512", null)
        ));

        var compiled = RetentionFilterCompiler.compile(TargetType.SWARM_TRACKER, expr);
        assertEquals(
                "((peer_id IS NOT NULL AND peer_id <> '') AND (LOWER(peer_client_name) = LOWER(?)) "
                        + "AND (to_peer_traffic <= ?) AND (from_peer_traffic > ?) "
                        + "AND (to_peer_traffic_offset = ?) AND (from_peer_traffic_offset <> ?))",
                compiled.sql()
        );
        assertEquals(List.of("qBittorrent", 0L, 1_048_576L, 0L, 512L), compiled.parameters());
    }

    @Test
    void excludesHigherPriorityLongerRulesUsingNullSafeIsNotTrue() {
        var current = FilterNode.group(LogicOperator.AND, List.of(
                FilterNode.condition("module_name", ConditionOperator.EQUALS, "AutoRangeBan", true)
        ));
        var longer = FilterNode.group(LogicOperator.AND, List.of(
                FilterNode.condition("peer_client_name", ConditionOperator.CONTAINS, "Transmission", false)
        ));

        var compiled = RetentionFilterCompiler.compileWithExclusions(TargetType.BAN_HISTORY, current, List.of(longer));
        assertFalse(compiled.matchNone());
        assertEquals(
                "(((module_name = ?))) AND ((((peer_client_name ILIKE ? ESCAPE '!'))) IS NOT TRUE)",
                compiled.sql()
        );
        assertEquals(List.of("AutoRangeBan", "%Transmission%"), compiled.parameters());
    }

    @Test
    void shadowedByHigherPriorityMatchAllReturnsMatchNone() {
        var current = FilterNode.group(LogicOperator.AND, List.of(
                FilterNode.condition("peer_id", ConditionOperator.PREFIX, "-TR", true)
        ));
        var compiled = RetentionFilterCompiler.compileWithExclusions(
                TargetType.SWARM_TRACKER,
                current,
                List.of(FilterNode.matchAll())
        );
        assertTrue(compiled.matchNone());
    }

    @Test
    void rejectsInvalidFieldsOperatorsAndNesting() {
        assertThrows(BusinessException.class, () -> RetentionFilterCompiler.validateAndNormalize(
                TargetType.SWARM_TRACKER,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("module_name", ConditionOperator.EQUALS, "x", false)
                ))
        ));
        assertThrows(BusinessException.class, () -> RetentionFilterCompiler.validateAndNormalize(
                TargetType.BAN_HISTORY,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("peer_ip", ConditionOperator.EQUALS, "1.2.3.4", false)
                ))
        ));
        assertThrows(BusinessException.class, () -> RetentionFilterCompiler.validateAndNormalize(
                TargetType.SWARM_TRACKER,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("to_peer_traffic", ConditionOperator.CONTAINS, "100", false)
                ))
        ));
        assertThrows(BusinessException.class, () -> RetentionFilterCompiler.validateAndNormalize(
                TargetType.SWARM_TRACKER,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("to_peer_traffic", ConditionOperator.EQUALS, "not-a-number", null)
                ))
        ));
        assertThrows(BusinessException.class, () -> RetentionFilterCompiler.validateAndNormalize(
                TargetType.BAN_HISTORY,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.group(LogicOperator.OR, List.of())
                ))
        ));
    }
}
