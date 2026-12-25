package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.HomepageBanTrendModels.DailyBanTrends;
import com.ghostchu.btn.sparkle.mapper.HomepageBanTrendMapper;
import com.ghostchu.btn.sparkle.mapper.HomepageBanTrendMapper.DailyModuleCount;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomepageBanTrendServiceTest {
    @Test
    void groupsRowsByUtcDateAndModuleNameUsingAggregate() {
        var mapper = mock(HomepageBanTrendMapper.class);
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 2);
        OffsetDateTime startAt = from.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime endAt = to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);

        when(mapper.aggregateAvailable()).thenReturn(true);
        when(mapper.selectDailyModuleCounts(startAt, endAt, true)).thenReturn(List.of(
                new DailyModuleCount(from, "com.ghostchu.peerbanhelper.module.impl.rule.IPBlackList", 10L),
                new DailyModuleCount(from, "", 3L),
                new DailyModuleCount(to, "com.ghostchu.peerbanhelper.module.impl.rule.ProgressCheatBlocker", 25L)
        ));

        var service = new HomepageBanTrendService(mapper, null, new ObjectMapper());
        List<DailyBanTrends> result = service.daily(from, to);

        assertEquals(List.of(
                new DailyBanTrends("2026-12-01", Map.of(
                        "com.ghostchu.peerbanhelper.module.impl.rule.IPBlackList", 10L,
                        "Unknown", 3L
                )),
                new DailyBanTrends("2026-12-02", Map.of(
                        "com.ghostchu.peerbanhelper.module.impl.rule.ProgressCheatBlocker", 25L
                ))
        ), result);
        verify(mapper).selectDailyModuleCounts(startAt, endAt, true);
    }

    @Test
    void fallsBackToRawBanHistoryWhenAggregateQueryFails() {
        var mapper = mock(HomepageBanTrendMapper.class);
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 1);
        OffsetDateTime startAt = from.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime endAt = to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);

        when(mapper.aggregateAvailable()).thenReturn(true);
        when(mapper.selectDailyModuleCounts(startAt, endAt, true))
                .thenThrow(new IllegalStateException("aggregate unavailable"));
        when(mapper.selectDailyModuleCounts(startAt, endAt, false)).thenReturn(List.of(
                new DailyModuleCount(from, "AutoRangeBan", 7L)
        ));

        var service = new HomepageBanTrendService(mapper, null, new ObjectMapper());
        List<DailyBanTrends> result = service.daily(from, to);

        assertEquals(List.of(new DailyBanTrends("2026-12-01", Map.of("AutoRangeBan", 7L))), result);
        verify(mapper).selectDailyModuleCounts(startAt, endAt, false);
    }
}
