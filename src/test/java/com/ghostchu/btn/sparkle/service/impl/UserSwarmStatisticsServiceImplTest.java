package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.mapper.UserSwarmStatisticMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserSwarmStatisticsServiceImplTest {
    private final UserSwarmStatisticMapper mapper = mock(UserSwarmStatisticMapper.class);
    private final IUserService userService = mock(IUserService.class);
    private final AdminConfigService adminConfigService = mock(AdminConfigService.class);
    private final BtnRuntimeConfigService btnConfigService = mock(BtnRuntimeConfigService.class);
    private final UserSwarmStatisticsServiceImpl service = new UserSwarmStatisticsServiceImpl(
            mapper,
            userService,
            adminConfigService,
            btnConfigService
    );

    @Test
    void delegatesLeaderboardRankingAndSummaryUsingUtcDayWindow() {
        RuntimeConfigView config = mock(RuntimeConfigView.class);
        when(config.swarmStatisticsWindowDays()).thenReturn(7);
        when(adminConfigService.get()).thenReturn(config);
        when(userService.getSystemUids()).thenReturn(List.of(1L));
        when(btnConfigService.doubleValue("rankingWeights", "sentTrafficOtherAck")).thenReturn(20.0);
        when(btnConfigService.doubleValue("rankingWeights", "sentTrafficSelfReport")).thenReturn(10.0);
        when(btnConfigService.doubleValue("rankingWeights", "receivedTrafficOtherAck")).thenReturn(5.0);
        when(btnConfigService.doubleValue("rankingWeights", "receivedTrafficSelfReport")).thenReturn(1.0);

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDay = today.minusDays(6);
        var entry = new UserSwarmStatisticTrackRankingDto(1L, 42L, 100L, 50L, 200L, 80L);
        when(mapper.calcUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L)))
                .thenReturn(List.of(entry));
        when(mapper.calcUserRanking(42L, fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L)))
                .thenReturn(entry);
        when(mapper.selectUserWindowTraffic(42L, fromDay, today))
                .thenReturn(entry);

        assertEquals(List.of(entry), service.getUsersRanking());
        assertSame(entry, service.getUserRanking(42L));
        assertSame(entry, service.getUserWindowTraffic(42L));

        verify(mapper).calcUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L));
        verify(mapper).calcUserRanking(42L, fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L));
        verify(mapper).selectUserWindowTraffic(42L, fromDay, today);
    }
}
