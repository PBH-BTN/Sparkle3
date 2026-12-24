package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.mapper.UserSwarmStatisticMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserSwarmStatisticsServiceImpl implements IUserSwarmStatisticsService {
    private final UserSwarmStatisticMapper userSwarmStatisticMapper;
    private final IUserService userService;
    private final AdminConfigService adminConfigService;
    private final BtnRuntimeConfigService btnConfigService;

    @Override
    public @NotNull List<UserSwarmStatisticTrackRankingDto> getUsersRanking() {
        DayWindow window = currentWindow();
        return userSwarmStatisticMapper.calcUsersRanking(
                window.fromDay(),
                window.throughDay(),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficSelfReport"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficSelfReport"),
                userService.getSystemUids()
        );
    }

    @Override
    public @Nullable UserSwarmStatisticTrackRankingDto getUserRanking(long userId) {
        DayWindow window = currentWindow();
        return userSwarmStatisticMapper.calcUserRanking(
                userId,
                window.fromDay(),
                window.throughDay(),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficSelfReport"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficSelfReport"),
                userService.getSystemUids()
        );
    }

    @Override
    public @Nullable UserSwarmStatisticTrackRankingDto getUserWindowTraffic(long userId) {
        DayWindow window = currentWindow();
        return userSwarmStatisticMapper.selectUserWindowTraffic(
                userId,
                window.fromDay(),
                window.throughDay()
        );
    }

    private DayWindow currentWindow() {
        int windowDays = Math.max(1, adminConfigService.get().swarmStatisticsWindowDays());
        LocalDate throughDay = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDay = throughDay.minusDays(windowDays - 1L);
        return new DayWindow(fromDay, throughDay);
    }

    private record DayWindow(LocalDate fromDay, LocalDate throughDay) {
    }
}
