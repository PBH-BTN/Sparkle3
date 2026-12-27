package com.ghostchu.btn.sparkle.service.retention;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.SaveRetentionRuleRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper.RetentionRuleRow;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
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

    private final DataRetentionMapper dataRetentionMapper;
    private final ObjectMapper objectMapper;

    public List<RetentionRuleView> list(@Nullable TargetType targetType) {
        return dataRetentionMapper.listRules(targetType == null ? null : targetType.name())
                .stream().map(this::toView).toList();
    }

    public List<RetentionRuleView> listEnabled(TargetType targetType) {
        return dataRetentionMapper.listEnabledRules(targetType.name())
                .stream().map(this::toView).toList();
    }

    @Transactional(rollbackFor = BusinessException.class)
    public RetentionRuleView create(SaveRetentionRuleRequest request, @Nullable Long operatorId) throws BusinessException {
        ValidatedRule validated = validate(request);
        String json = serialize(validated.filterExpression());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return toView(dataRetentionMapper.insertRule(
                validated.targetType().name(),
                validated.name(),
                validated.enabled(),
                validated.priority(),
                validated.retentionMs(),
                json,
                now,
                now,
                operatorId));
    }

    @Transactional(rollbackFor = BusinessException.class)
    public RetentionRuleView update(long id, SaveRetentionRuleRequest request, @Nullable Long operatorId) throws BusinessException {
        ValidatedRule validated = validate(request);
        String json = serialize(validated.filterExpression());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        RetentionRuleRow updated = dataRetentionMapper.updateRule(
                id,
                validated.targetType().name(),
                validated.name(),
                validated.enabled(),
                validated.priority(),
                validated.retentionMs(),
                json,
                now,
                operatorId);
        if (updated == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Retention rule not found");
        }
        return toView(updated);
    }

    @Transactional(rollbackFor = BusinessException.class)
    public void delete(long id) throws BusinessException {
        int removed = dataRetentionMapper.deleteRule(id);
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

    private RetentionRuleView toView(RetentionRuleRow row) {
        return new RetentionRuleView(
                row.id(),
                TargetType.valueOf(row.targetType()),
                row.name(),
                row.enabled(),
                row.priority(),
                row.retentionMs(),
                deserialize(row.filterExpression()),
                row.createdAt(),
                row.updatedAt()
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
