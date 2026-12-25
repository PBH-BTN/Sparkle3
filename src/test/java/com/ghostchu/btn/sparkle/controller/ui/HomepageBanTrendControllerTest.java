package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.HomepageBanTrendModels.DailyBanTrends;
import com.ghostchu.btn.sparkle.service.HomepageBanTrendService;
import com.ghostchu.btn.sparkle.service.HomepageStatisticsRefreshService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomepageBanTrendControllerTest {
    @Test
    void returnsNotFoundWhenModuleDisabled() {
        var service = mock(HomepageBanTrendService.class);
        var refreshService = mock(HomepageStatisticsRefreshService.class);
        when(refreshService.isBanTrendsEnabled()).thenReturn(false);

        var controller = new HomepageBanTrendController(service, refreshService);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.daily(today.minusDays(6), today));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void rejectsInvalidDateRanges() {
        var service = mock(HomepageBanTrendService.class);
        var refreshService = mock(HomepageStatisticsRefreshService.class);
        when(refreshService.isBanTrendsEnabled()).thenReturn(true);

        var controller = new HomepageBanTrendController(service, refreshService);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.daily(today, today.minusDays(1))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.daily(today.minusDays(90), today)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.daily(today, today.plusDays(1))).getStatusCode());
    }

    @Test
    void delegatesValidRangeToService() {
        var service = mock(HomepageBanTrendService.class);
        var refreshService = mock(HomepageStatisticsRefreshService.class);
        when(refreshService.isBanTrendsEnabled()).thenReturn(true);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate from = today.minusDays(6);
        List<DailyBanTrends> expected = List.of(
                new DailyBanTrends(from.toString(), Map.of("IPBlackList", 12L))
        );
        when(service.daily(from, today)).thenReturn(expected);

        var controller = new HomepageBanTrendController(service, refreshService);
        List<DailyBanTrends> actual = controller.daily(from, today);

        assertEquals(expected, actual);
        verify(service).daily(from, today);
    }
}
