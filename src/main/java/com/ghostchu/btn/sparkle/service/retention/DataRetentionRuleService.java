package com.ghostchu.btn.sparkle.service.retention;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.SaveRetentionRuleRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DataRetentionRuleService {
    public static final long MIN_RETENTION_MS = 60_000L;
    public static final long MAX_RETENTION_MS = 315_360_000_000L;
    public static final int MIN_PRIORITY = -10_000;
    public static final int MAX_PRIORITY = 10_000;
    public static final int MAX_NAME_LENGTH = 128;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public List<RetentionRuleView> list(@Nullable TargetType targetType) {
        if (targetType == null) {
            return jdbc.query("""
                    SELECT id, target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at
                    FROM public.data_retention_rules
                    ORDER BY target_type ASC, priority ASC, id ASC
                    """, rowMapper());
        }
        return jdbc.query("""
                SELECT id, target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at
                FROM public.data_retention_rules
                WHERE target_type = ?
                ORDER BY priority ASC, id ASC
                """, rowMapper(), targetType.name());
    }

    public List<RetentionRuleView> listEnabled(TargetType targetType) {
        return jdbc.query("""
                SELECT id, target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at
                FROM public.data_retention_rules
                WHERE target_type = ? AND enabled = TRUE
                ORDER BY priority ASC, id ASC
                """, rowMapper(), targetType.name());
    }

    @Transactional(rollbackFor = BusinessException.class)
    public RetentionRuleView create(SaveRetentionRuleRequest request, @Nullable Long operatorId) throws BusinessException {
        ValidatedRule validated = validate(request);
        String json = serialize(validated.filterExpression());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return jdbc.queryForObject("""
                INSERT INTO public.data_retention_rules
                    (target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?)
                RETURNING id, target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at
                """, rowMapper(),
                validated.targetType().name(),
                validated.name(),
                validated.enabled(),
                validated.priority(),
                validated.retentionMs(),
                json,
                now,
                now,
                operatorId);
    }

    @Transactional(rollbackFor = BusinessException.class)
    public RetentionRuleView update(long id, SaveRetentionRuleRequest request, @Nullable Long operatorId) throws BusinessException {
        ValidatedRule validated = validate(request);
        String json = serialize(validated.filterExpression());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<RetentionRuleView> updated = jdbc.query("""
                UPDATE public.data_retention_rules
                SET target_type = ?,
                    name = ?,
                    enabled = ?,
                    priority = ?,
                    retention_ms = ?,
                    filter_expression = CAST(? AS jsonb),
                    updated_at = ?,
                    updated_by = ?
                WHERE id = ?
                RETURNING id, target_type, name, enabled, priority, retention_ms, filter_expression, created_at, updated_at
                """, rowMapper(),
                validated.targetType().name(),
                validated.name(),
                validated.enabled(),
                validated.priority(),
                validated.retentionMs(),
                json,
                now,
                operatorId,
                id);
        if (updated.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Retention rule not found");
        }
        return updated.getFirst();
    }

    @Transactional(rollbackFor = BusinessException.class)
    public void delete(long id) throws BusinessException {
        int removed = jdbc.update("DELETE FROM public.data_retention_rules WHERE id = ?", id);
        if (removed == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Retention rule not found");
        }
    }

    private ValidatedRule validate(SaveRetentionRuleRequest request) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Rule payload is required");
        }
        if (request.targetType() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Target type is required");
        }
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Rule name must be 1 to " + MAX_NAME_LENGTH + " characters");
        }
        if (request.retentionMs() == null
                || request.retentionMs() < MIN_RETENTION_MS
                || request.retentionMs() > MAX_RETENTION_MS) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "Retention duration must be between " + MIN_RETENTION_MS + " and " + MAX_RETENTION_MS + " ms"
            );
        }
        int priority = request.priority() == null ? 0 : request.priority();
        if (priority < MIN_PRIORITY || priority > MAX_PRIORITY) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "Rule priority must be between " + MIN_PRIORITY + " and " + MAX_PRIORITY
            );
        }
        boolean enabled = request.enabled() == null || request.enabled();
        FilterNode normalizedFilter = RetentionFilterCompiler.validateAndNormalize(
                request.targetType(),
                request.filterExpression()
        );
        return new ValidatedRule(request.targetType(), name, enabled, priority, request.retentionMs(), normalizedFilter);
    }

    private RowMapper<RetentionRuleView> rowMapper() {
        return (rs, rowNum) -> new RetentionRuleView(
                rs.getLong("id"),
                TargetType.valueOf(rs.getString("target_type")),
                rs.getString("name"),
                rs.getBoolean("enabled"),
                rs.getInt("priority"),
                rs.getLong("retention_ms"),
                deserialize(rs.getString("filter_expression")),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class)
        );
    }

    private String serialize(FilterNode filter) {
        try {
            return objectMapper.writeValueAsString(filter);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize retention filter expression", exception);
        }
    }

    private FilterNode deserialize(String json) {
        if (json == null || json.isBlank()) {
            return FilterNode.matchAll();
        }
        try {
            return objectMapper.readValue(json, FilterNode.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to parse stored retention filter expression", exception);
        }
    }

    private record ValidatedRule(
            TargetType targetType,
            String name,
            boolean enabled,
            int priority,
            long retentionMs,
            FilterNode filterExpression
    ) {
    }
}
