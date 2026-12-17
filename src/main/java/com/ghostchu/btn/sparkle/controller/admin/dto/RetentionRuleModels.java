package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class RetentionRuleModels {
    private RetentionRuleModels() {
    }

    @Schema(description = "Reported dataset targeted by a custom retention rule.")
    public enum TargetType {
        BAN_HISTORY,
        SWARM_TRACKER
    }

    @Schema(description = "Logical combinator for a filter group.")
    public enum LogicOperator {
        AND,
        OR
    }

    @Schema(description = "Comparison operator for a single field condition.")
    public enum ConditionOperator {
        EQUALS,
        NOT_EQUALS,
        PREFIX,
        CONTAINS,
        NOT_CONTAINS,
        IS_EMPTY,
        IS_NOT_EMPTY,
        GREATER_THAN,
        GREATER_THAN_OR_EQUAL,
        LESS_THAN,
        LESS_THAN_OR_EQUAL
    }

    @Schema(description = "Recursive filter expression node. A GROUP combines child nodes with AND/OR; a CONDITION tests one field.")
    public record FilterNode(
            @Schema(description = "Node type.", allowableValues = {"GROUP", "CONDITION"}, requiredMode = Schema.RequiredMode.REQUIRED)
            String type,
            @Schema(description = "AND/OR for GROUP nodes, or a ConditionOperator name for CONDITION nodes.", requiredMode = Schema.RequiredMode.REQUIRED)
            String operator,
            @Schema(description = "Child nodes when type is GROUP. An empty list at the root group matches all records.")
            List<FilterNode> children,
            @Schema(description = "Target column identifier when type is CONDITION.")
            String field,
            @Schema(description = "Comparison value when type is CONDITION (string for text fields, integer string for numeric fields).")
            String value,
            @Schema(description = "Whether text comparison is case-sensitive. Defaults to false.")
            Boolean caseSensitive
    ) {
        public static FilterNode matchAll() {
            return new FilterNode("GROUP", LogicOperator.AND.name(), List.of(), null, null, null);
        }

        public static FilterNode group(LogicOperator operator, List<FilterNode> children) {
            return new FilterNode("GROUP", operator.name(), children, null, null, null);
        }

        public static FilterNode condition(String field, ConditionOperator operator, String value, Boolean caseSensitive) {
            return new FilterNode("CONDITION", operator.name(), null, field, value, caseSensitive);
        }
    }

    @Schema(description = "Custom data retention rule.")
    public record RetentionRuleView(
            @Schema(description = "Rule identifier.")
            long id,
            @Schema(description = "Dataset targeted by this rule.")
            TargetType targetType,
            @Schema(description = "Human-readable rule name.")
            String name,
            @Schema(description = "Whether the rule participates in scheduled retention cleanup.")
            boolean enabled,
            @Schema(description = "Evaluation priority. Lower values take precedence when multiple rules match.")
            int priority,
            @Schema(description = "Retention duration in milliseconds.")
            long retentionMs,
            @Schema(description = "Filter expression tree. An empty root group matches all records.")
            FilterNode filterExpression,
            @Schema(description = "Creation timestamp.")
            OffsetDateTime createdAt,
            @Schema(description = "Last modification timestamp.")
            OffsetDateTime updatedAt
    ) {
    }

    @Schema(description = "Create or update request for a custom retention rule.")
    public record SaveRetentionRuleRequest(
            @Schema(description = "Dataset targeted by this rule.", requiredMode = Schema.RequiredMode.REQUIRED)
            TargetType targetType,
            @Schema(description = "Human-readable rule name.", requiredMode = Schema.RequiredMode.REQUIRED)
            String name,
            @Schema(description = "Whether the rule is enabled.")
            Boolean enabled,
            @Schema(description = "Evaluation priority. Lower values take precedence.")
            Integer priority,
            @Schema(description = "Retention duration in milliseconds (60000 to 315360000000).", requiredMode = Schema.RequiredMode.REQUIRED)
            Long retentionMs,
            @Schema(description = "Filter expression tree. Null or an empty root group matches all records.")
            FilterNode filterExpression
    ) {
    }
}
