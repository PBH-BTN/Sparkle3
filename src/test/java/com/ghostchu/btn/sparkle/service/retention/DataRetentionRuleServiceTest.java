package com.ghostchu.btn.sparkle.service.retention;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.SaveRetentionRuleRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DataRetentionRuleServiceTest {

    @Test
    void retentionRulesEndpointsAreRestrictedToAdministrators() {
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/retention-rules"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/retention-rules"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/retention-rules/1"));
        assertFalse(AdminPolicy.canAccessModeratorModule("DELETE", "/api/admin/retention-rules/1"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/storage/hypertables/public/ban_history"));
    }

    @Test
    void rejectsOutOfBoundsRetentionDurationOrBlankName() {
        var service = new DataRetentionRuleService(mock(DataRetentionMapper.class), new ObjectMapper());
        assertThrows(BusinessException.class, () -> service.create(
                new SaveRetentionRuleRequest(TargetType.BAN_HISTORY, "   ", true, 0, 86_400_000L, FilterNode.matchAll()),
                1L
        ));
        assertThrows(BusinessException.class, () -> service.create(
                new SaveRetentionRuleRequest(TargetType.BAN_HISTORY, "Too short", true, 0, 1_000L, FilterNode.matchAll()),
                1L
        ));
        assertThrows(BusinessException.class, () -> service.create(
                new SaveRetentionRuleRequest(TargetType.SWARM_TRACKER, "Bad priority", true, 99_999, 86_400_000L, FilterNode.matchAll()),
                1L
        ));
    }
}
