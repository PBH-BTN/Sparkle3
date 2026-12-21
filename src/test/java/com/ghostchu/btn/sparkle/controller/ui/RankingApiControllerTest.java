package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RankingApiControllerTest {
    private final IUserSwarmStatisticsService statistics = mock(IUserSwarmStatisticsService.class);
    private final AdminConfigService config = mock(AdminConfigService.class);
    private final RankingApiController controller = new RankingApiController(null, statistics, config, null);
    private final SparkleUserDetails principal = mock(SparkleUserDetails.class);

    @Test
    void selfReturnsOnlyCallerRankWithoutLoadingLeaderboard() throws Exception {
        var settings = mock(RuntimeConfigView.class);
        when(config.get()).thenReturn(settings);
        when(settings.swarmStatisticsEnabled()).thenReturn(true);
        when(principal.getUserId()).thenReturn(42L);
        var resolver = mock(HandlerMethodArgumentResolver.class);
        when(resolver.supportsParameter(any())).thenReturn(true);
        when(resolver.resolveArgument(any(), any(), any(), any())).thenReturn(principal);
        var mvc = MockMvcBuilders.standaloneSetup(controller).setCustomArgumentResolvers(resolver).build();
        var ranking = mock(UserSwarmStatisticTrackRankingDto.class);
        when(ranking.getRank()).thenReturn(1001L);
        when(statistics.getUserRanking(42L)).thenReturn(ranking).thenReturn(null);
        mvc.perform(get("/api/ui/ranking/self")).andExpect(status().isOk())
                .andExpect(content().string("{\"rank\":1001}"));
        assertNull(controller.self(principal).rank());
        verify(statistics, never()).getUsersRanking();
    }

    @Test
    void disabledStatisticsRejectRankLookup() {
        when(config.get()).thenReturn(mock(RuntimeConfigView.class));
        var error = assertThrows(BusinessException.class, () -> controller.self(principal));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verifyNoInteractions(statistics);
    }
}
