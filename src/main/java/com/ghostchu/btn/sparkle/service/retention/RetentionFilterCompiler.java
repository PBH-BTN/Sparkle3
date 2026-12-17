package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.ConditionOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.LogicOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates and compiles structured AND/OR retention filter trees into strictly parameterized SQL.
 */
public final class RetentionFilterCompiler {
    public static final int MAX_DEPTH = 4;
    public static final int MAX_CONDITIONS = 20;
    public static final int MAX_VALUE_LENGTH = 512;

    private static final Set<ConditionOperator> TEXT_OPERATORS = EnumSet.of(
            ConditionOperator.EQUALS,
            ConditionOperator.NOT_EQUALS,
            ConditionOperator.PREFIX,
            ConditionOperator.CONTAINS,
            ConditionOperator.NOT_CONTAINS,
            ConditionOperator.IS_EMPTY,
            ConditionOperator.IS_NOT_EMPTY
    );

    private static final Set<ConditionOperator> NUMERIC_OPERATORS = EnumSet.of(
            ConditionOperator.EQUALS,
            ConditionOperator.NOT_EQUALS,
            ConditionOperator.GREATER_THAN,
            ConditionOperator.GREATER_THAN_OR_EQUAL,
            ConditionOperator.LESS_THAN,
            ConditionOperator.LESS_THAN_OR_EQUAL
    );

    private static final Map<TargetType, Map<String, FieldSpec>> ALLOWED_FIELDS = Map.of(
            TargetType.BAN_HISTORY, Map.of(
                    "peer_id", new FieldSpec("peer_id", FieldKind.TEXT),
                    "peer_client_name", new FieldSpec("peer_client_name", FieldKind.TEXT),
                    "module_name", new FieldSpec("module_name", FieldKind.TEXT),
                    "rule", new FieldSpec("rule", FieldKind.TEXT)
            ),
            TargetType.SWARM_TRACKER, Map.of(
                    "peer_id", new FieldSpec("peer_id", FieldKind.TEXT),
                    "peer_client_name", new FieldSpec("peer_client_name", FieldKind.TEXT),
                    "to_peer_traffic", new FieldSpec("to_peer_traffic", FieldKind.NUMERIC),
                    "from_peer_traffic", new FieldSpec("from_peer_traffic", FieldKind.NUMERIC),
                    "to_peer_traffic_offset", new FieldSpec("to_peer_traffic_offset", FieldKind.NUMERIC),
                    "from_peer_traffic_offset", new FieldSpec("from_peer_traffic_offset", FieldKind.NUMERIC)
            )
    );

    private RetentionFilterCompiler() {
    }

    public static FilterNode validateAndNormalize(TargetType targetType, FilterNode root) throws BusinessException {
        if (targetType == null) {
            throw badRequest("Target type is required");
        }
        if (root == null) {
            return FilterNode.matchAll();
        }
        int[] conditionCount = {0};
        return normalizeGroup(targetType, root, 1, true, conditionCount);
    }

    public static CompiledPredicate compile(TargetType targetType, FilterNode root) {
        try {
            FilterNode normalized = validateAndNormalize(targetType, root);
            if (normalized.children() == null || normalized.children().isEmpty()) {
                return CompiledPredicate.all();
            }
            List<Object> params = new ArrayList<>();
            String sql = compileNode(targetType, normalized, params);
            return new CompiledPredicate(sql, List.copyOf(params), false, false);
        } catch (BusinessException exception) {
            throw new IllegalStateException("Stored retention filter expression is invalid: " + exception.getMessage(), exception);
        }
    }

    public static CompiledPredicate compileWithExclusions(
            TargetType targetType,
            FilterNode ruleExpression,
            List<FilterNode> excludedExpressions
    ) {
        CompiledPredicate base = compile(targetType, ruleExpression);
        if (excludedExpressions == null || excludedExpressions.isEmpty()) {
            return base;
        }
        List<String> parts = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (!base.matchAll()) {
            parts.add("(" + base.sql() + ")");
            params.addAll(base.parameters());
        }
        for (FilterNode excluded : excludedExpressions) {
            CompiledPredicate compiledExclusion = compile(targetType, excluded);
            if (compiledExclusion.matchAll()) {
                return CompiledPredicate.none();
            }
            parts.add("((" + compiledExclusion.sql() + ") IS NOT TRUE)");
            params.addAll(compiledExclusion.parameters());
        }
        if (parts.isEmpty()) {
            return CompiledPredicate.all();
        }
        return new CompiledPredicate(String.join(" AND ", parts), List.copyOf(params), false, false);
    }

    private static FilterNode normalizeGroup(
            TargetType targetType,
            FilterNode node,
            int depth,
            boolean isRoot,
            int[] conditionCount
    ) throws BusinessException {
        if (depth > MAX_DEPTH) {
            throw badRequest("Filter expression nesting depth must not exceed " + MAX_DEPTH);
        }
        if (node == null || !"GROUP".equalsIgnoreCase(trim(node.type()))) {
            throw badRequest("Filter expression root and nested groups must have type GROUP");
        }
        LogicOperator logic = parseLogicOperator(node.operator());
        List<FilterNode> rawChildren = node.children() == null ? List.of() : node.children();
        if (rawChildren.isEmpty()) {
            if (isRoot) {
                return FilterNode.group(logic, List.of());
            }
            throw badRequest("Nested filter group must contain at least one condition");
        }
        List<FilterNode> normalizedChildren = new ArrayList<>(rawChildren.size());
        for (FilterNode child : rawChildren) {
            if (child == null) {
                throw badRequest("Filter node must not be null");
            }
            String childType = trim(child.type());
            if ("GROUP".equalsIgnoreCase(childType)) {
                normalizedChildren.add(normalizeGroup(targetType, child, depth + 1, false, conditionCount));
            } else if ("CONDITION".equalsIgnoreCase(childType)) {
                conditionCount[0]++;
                if (conditionCount[0] > MAX_CONDITIONS) {
                    throw badRequest("Filter expression must not exceed " + MAX_CONDITIONS + " conditions");
                }
                normalizedChildren.add(normalizeCondition(targetType, child));
            } else {
                throw badRequest("Unsupported filter node type: " + child.type());
            }
        }
        return FilterNode.group(logic, List.copyOf(normalizedChildren));
    }

    private static FilterNode normalizeCondition(TargetType targetType, FilterNode node) throws BusinessException {
        String field = trim(node.field()).toLowerCase(Locale.ROOT);
        FieldSpec spec = ALLOWED_FIELDS.getOrDefault(targetType, Map.of()).get(field);
        if (spec == null) {
            throw badRequest("Unsupported filter field for " + targetType.name() + ": " + node.field());
        }
        ConditionOperator operator = parseConditionOperator(node.operator());
        if (spec.kind() == FieldKind.TEXT) {
            if (!TEXT_OPERATORS.contains(operator)) {
                throw badRequest("Operator " + operator.name() + " is not supported for text field " + field);
            }
            if (operator == ConditionOperator.IS_EMPTY || operator == ConditionOperator.IS_NOT_EMPTY) {
                return FilterNode.condition(spec.column(), operator, null, null);
            }
            String value = node.value();
            if (value == null || value.isEmpty()) {
                throw badRequest("Value is required for field " + field);
            }
            if (value.length() > MAX_VALUE_LENGTH) {
                throw badRequest("Filter value must not exceed " + MAX_VALUE_LENGTH + " characters");
            }
            return FilterNode.condition(spec.column(), operator, value, Boolean.TRUE.equals(node.caseSensitive()));
        } else {
            if (!NUMERIC_OPERATORS.contains(operator)) {
                throw badRequest("Operator " + operator.name() + " is not supported for numeric field " + field);
            }
            String raw = trim(node.value());
            if (raw.isEmpty()) {
                throw badRequest("Numeric value is required for field " + field);
            }
            long parsed;
            try {
                parsed = Long.parseLong(raw);
            } catch (NumberFormatException exception) {
                throw badRequest("Numeric value must be a valid 64-bit integer for field " + field);
            }
            return FilterNode.condition(spec.column(), operator, Long.toString(parsed), null);
        }
    }

    private static String compileNode(TargetType targetType, FilterNode node, List<Object> params) {
        if ("GROUP".equalsIgnoreCase(node.type())) {
            String joiner = " " + LogicOperator.valueOf(node.operator().toUpperCase(Locale.ROOT)).name() + " ";
            List<String> compiled = new ArrayList<>(node.children().size());
            for (FilterNode child : node.children()) {
                compiled.add(compileNode(targetType, child, params));
            }
            return "(" + String.join(joiner, compiled) + ")";
        }
        FieldSpec spec = ALLOWED_FIELDS.get(targetType).get(node.field());
        ConditionOperator op = ConditionOperator.valueOf(node.operator().toUpperCase(Locale.ROOT));
        String col = spec.column();
        if (spec.kind() == FieldKind.NUMERIC) {
            long value = Long.parseLong(node.value());
            params.add(value);
            return switch (op) {
                case EQUALS -> "(" + col + " = ?)";
                case NOT_EQUALS -> "(" + col + " <> ?)";
                case GREATER_THAN -> "(" + col + " > ?)";
                case GREATER_THAN_OR_EQUAL -> "(" + col + " >= ?)";
                case LESS_THAN -> "(" + col + " < ?)";
                case LESS_THAN_OR_EQUAL -> "(" + col + " <= ?)";
                default -> throw new IllegalStateException("Unexpected numeric operator: " + op);
            };
        }
        boolean caseSensitive = Boolean.TRUE.equals(node.caseSensitive());
        return switch (op) {
            case EQUALS -> {
                params.add(node.value());
                yield caseSensitive ? "(" + col + " = ?)" : "(LOWER(" + col + ") = LOWER(?))";
            }
            case NOT_EQUALS -> {
                params.add(node.value());
                yield caseSensitive
                        ? "(" + col + " IS NULL OR " + col + " <> ?)"
                        : "(" + col + " IS NULL OR LOWER(" + col + ") <> LOWER(?))";
            }
            case PREFIX -> {
                params.add(escapeLike(node.value()) + "%");
                yield "(" + col + (caseSensitive ? " LIKE " : " ILIKE ") + "? ESCAPE '!')";
            }
            case CONTAINS -> {
                params.add("%" + escapeLike(node.value()) + "%");
                yield "(" + col + (caseSensitive ? " LIKE " : " ILIKE ") + "? ESCAPE '!')";
            }
            case NOT_CONTAINS -> {
                params.add("%" + escapeLike(node.value()) + "%");
                yield "(" + col + " IS NULL OR " + col + (caseSensitive ? " NOT LIKE " : " NOT ILIKE ") + "? ESCAPE '!')";
            }
            case IS_EMPTY -> "(" + col + " IS NULL OR " + col + " = '')";
            case IS_NOT_EMPTY -> "(" + col + " IS NOT NULL AND " + col + " <> '')";
            default -> throw new IllegalStateException("Unexpected text operator: " + op);
        };
    }

    static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static LogicOperator parseLogicOperator(String value) throws BusinessException {
        try {
            return LogicOperator.valueOf(trim(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw badRequest("Unsupported group operator: " + value);
        }
    }

    private static ConditionOperator parseConditionOperator(String value) throws BusinessException {
        try {
            return ConditionOperator.valueOf(trim(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw badRequest("Unsupported condition operator: " + value);
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, message);
    }

    private enum FieldKind {
        TEXT,
        NUMERIC
    }

    private record FieldSpec(String column, FieldKind kind) {}

    public record CompiledPredicate(
            String sql,
            List<Object> parameters,
            boolean matchAll,
            boolean matchNone
    ) {
        public static CompiledPredicate all() {
            return new CompiledPredicate("TRUE", List.of(), true, false);
        }

        public static CompiledPredicate none() {
            return new CompiledPredicate("FALSE", List.of(), false, true);
        }
    }
}
