package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public interface IUserSwarmStatisticsService {

    @NotNull List<UserSwarmStatisticTrackRankingDto> getUsersRanking();

    @Nullable UserSwarmStatisticTrackRankingDto getUserRanking(long userId);

    @Nullable UserSwarmStatisticTrackRankingDto getUserWindowTraffic(long userId);

    void clearRankingCache();
}
