package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;

public interface UserSwarmStatisticMapper {
    @NotNull
    List<UserSwarmStatisticTrackRankingDto> calcUsersRanking(@Param("fromDay") @NotNull LocalDate fromDay,
                                                             @Param("throughDay") @NotNull LocalDate throughDay,
                                                             @Param("sentTrafficOtherAckWeight") double sentTrafficOtherAckWeight,
                                                             @Param("sentTrafficSelfReportWeight") double sentTrafficSelfReportWeight,
                                                             @Param("receivedTrafficOtherAckWeight") double receivedTrafficOtherAckWeight,
                                                             @Param("receivedTrafficSelfReportWeight") double receivedTrafficSelfReportWeight,
                                                             @Param("ignoreUserIds") List<Long> ignoreUserIds);

    @NotNull
    List<UserSwarmStatisticTrackRankingDto> calcAllUsersRanking(@Param("fromDay") @NotNull LocalDate fromDay,
                                                                @Param("throughDay") @NotNull LocalDate throughDay,
                                                                @Param("sentTrafficOtherAckWeight") double sentTrafficOtherAckWeight,
                                                                @Param("sentTrafficSelfReportWeight") double sentTrafficSelfReportWeight,
                                                                @Param("receivedTrafficOtherAckWeight") double receivedTrafficOtherAckWeight,
                                                                @Param("receivedTrafficSelfReportWeight") double receivedTrafficSelfReportWeight,
                                                                @Param("ignoreUserIds") List<Long> ignoreUserIds);

    @Nullable
    UserSwarmStatisticTrackRankingDto calcUserRanking(@Param("userId") long userId,
                                                      @Param("fromDay") @NotNull LocalDate fromDay,
                                                      @Param("throughDay") @NotNull LocalDate throughDay,
                                                      @Param("sentTrafficOtherAckWeight") double sentTrafficOtherAckWeight,
                                                      @Param("sentTrafficSelfReportWeight") double sentTrafficSelfReportWeight,
                                                      @Param("receivedTrafficOtherAckWeight") double receivedTrafficOtherAckWeight,
                                                      @Param("receivedTrafficSelfReportWeight") double receivedTrafficSelfReportWeight,
                                                      @Param("ignoreUserIds") List<Long> ignoreUserIds);

    @Nullable
    UserSwarmStatisticTrackRankingDto selectUserWindowTraffic(@Param("userId") long userId,
                                                              @Param("fromDay") @NotNull LocalDate fromDay,
                                                              @Param("throughDay") @NotNull LocalDate throughDay);
}
