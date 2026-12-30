package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ConfigUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ModuleConfig;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.impl.StatisticsRefreshServiceImpl;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskManualExecutionService;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.support.CronTrigger;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomepageStatisticsRefreshServiceTest {
    @Test
    void homepageVisibilityMatchesEveryModuleSwitch() {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of(
                "sparkle.homepage-statistics-refresh.modules.ban-history.enabled", "false",
                "sparkle.homepage-statistics-refresh.modules.network-charts.enabled", "false",
                "sparkle.homepage-statistics-refresh.modules.companion-charts.enabled", "false",
                "sparkle.homepage-statistics-refresh.modules.ip-flags.enabled", "false",
                "sparkle.homepage-statistics-refresh.modules.ban-trends.enabled", "false"
        ));
        var tasks = mock(TaskStatusService.class);
        TaskScheduler scheduler = mockScheduler();
        HomepageStatisticsRefreshService service = new HomepageStatisticsRefreshService(
                mock(StatisticsRefreshServiceImpl.class), mock(HomeStatisticsService.class),
                mock(HomepageIpFlagService.class), mock(HomepageBanTrendService.class),
                config, tasks, mock(TaskManualExecutionService.class), scheduler);

        assertEquals(Map.of(
                "ban-history", false, "active-apps", true, "swarm-tracker", true,
                "torrents", true, "network-charts", false, "companion-charts", false,
                "ip-flags", false, "ban-trends", false
        ), service.enabledModules());
        assertFalse(service.isIpFlagsEnabled());
        assertFalse(service.isBanTrendsEnabled());
        service.runScheduledRefreshes();
        verify(tasks).configure(argThat((TaskDefinition task) ->
                task.id().equals("homepage-statistics-ip-flags") && !task.enabled()));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.requestRefresh("ip-flags", null)).getStatusCode());
    }

    @Test
    void initializeRegistersCronSchedulesWithoutImmediateRefresh() throws Exception {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of());
        StatisticsRefreshServiceImpl stats = mock(StatisticsRefreshServiceImpl.class);
        HomeStatisticsService homeStats = mock(HomeStatisticsService.class);
        HomepageIpFlagService ipFlags = mock(HomepageIpFlagService.class);
        HomepageBanTrendService banTrends = mock(HomepageBanTrendService.class);
        TaskScheduler scheduler = mockScheduler();

        HomepageStatisticsRefreshService service = new HomepageStatisticsRefreshService(
                stats, homeStats, ipFlags, banTrends,
                config, mock(TaskStatusService.class), mock(TaskManualExecutionService.class), scheduler);

        service.initialize();

        verify(scheduler, times(8)).schedule(any(Runnable.class), any(CronTrigger.class));
        verify(stats, never()).onBanCountRefresh();
        verify(stats, never()).onUserAppUpdate();
        verify(stats, never()).onSwarmTracker();
        verify(stats, never()).onTorrentUpdate();
        verify(homeStats, never()).refreshNetworkStatistics();
        verify(homeStats, never()).refreshCompanionStatistics();
        verify(ipFlags, never()).publish();
        verify(banTrends, never()).refreshCache();

        // Repeated calls with unchanged cron keep existing futures.
        service.refreshSchedules();
        verify(scheduler, times(8)).schedule(any(Runnable.class), any(CronTrigger.class));
    }

    @Test
    void updateConfigValidatesCronSupportsDisableAndReschedules() throws Exception {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of());
        TaskScheduler scheduler = mockScheduler();
        HomepageStatisticsRefreshService service = new HomepageStatisticsRefreshService(
                mock(StatisticsRefreshServiceImpl.class), mock(HomeStatisticsService.class),
                mock(HomepageIpFlagService.class), mock(HomepageBanTrendService.class),
                config, mock(TaskStatusService.class), mock(TaskManualExecutionService.class), scheduler);

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.updateConfig(new ConfigUpdate(List.of(
                        new ModuleConfig("network-charts", true, "not-a-cron"))), 1L)).getStatusCode());

        var updated = service.updateConfig(new ConfigUpdate(List.of(
                new ModuleConfig("network-charts", true, "0 */15 * * * *"),
                new ModuleConfig("ban-trends", true, "-")
        )), 1L);

        verify(config).update("sparkle.homepage-statistics-refresh.modules.network-charts.schedule", "0 */15 * * * *", 1L);
        verify(config).update("sparkle.homepage-statistics-refresh.modules.ban-trends.schedule", "-", 1L);
        verify(scheduler, times(7)).schedule(any(Runnable.class), any(CronTrigger.class));

        var networkStatus = updated.modules().stream()
                .filter(m -> m.module().equals("network-charts")).findFirst().orElseThrow();
        assertEquals("0 */15 * * * *", networkStatus.schedule());
        assertNotNull(networkStatus.nextRefreshAt());

        var banTrendStatus = updated.modules().stream()
                .filter(m -> m.module().equals("ban-trends")).findFirst().orElseThrow();
        assertEquals("-", banTrendStatus.schedule());
        assertNull(banTrendStatus.nextRefreshAt());
    }

    @Test
    void legacyIntervalMinutesConvertsToCronWhenScheduleUnset() {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of(
                "sparkle.homepage-statistics-refresh.modules.ban-history.refresh-interval-minutes", "15",
                "sparkle.homepage-statistics-refresh.modules.torrents.refresh-interval-minutes", "120",
                "sparkle.homepage-statistics-refresh.modules.ip-flags.refresh-interval-minutes", "1",
                "sparkle.homepage-statistics-refresh.modules.network-charts.schedule", "0 5 * * * *",
                "sparkle.homepage-statistics-refresh.modules.network-charts.refresh-interval-minutes", "3"
        ));
        HomepageStatisticsRefreshService service = new HomepageStatisticsRefreshService(
                mock(StatisticsRefreshServiceImpl.class), mock(HomeStatisticsService.class),
                mock(HomepageIpFlagService.class), mock(HomepageBanTrendService.class),
                config, mock(TaskStatusService.class), mock(TaskManualExecutionService.class), mockScheduler());

        var modules = service.getStatus().modules();
        assertEquals("0 */15 * * * *", findSchedule(modules, "ban-history"));
        assertEquals("0 0 */2 * * *", findSchedule(modules, "torrents"));
        assertEquals("0 * * * * *", findSchedule(modules, "ip-flags"));
        assertEquals("0 5 * * * *", findSchedule(modules, "network-charts"));
    }

    @Test
    void removedTrafficModuleCannotBeRefreshedOrConfigured() throws Exception {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of());
        HomepageStatisticsRefreshService service = new HomepageStatisticsRefreshService(
                mock(StatisticsRefreshServiceImpl.class), mock(HomeStatisticsService.class),
                mock(HomepageIpFlagService.class), mock(HomepageBanTrendService.class),
                config, mock(TaskStatusService.class),
                mock(TaskManualExecutionService.class), mockScheduler());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.requestRefresh("bittorrent-traffic", null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.updateConfig(new ConfigUpdate(List.of(
                        new ModuleConfig("bittorrent-traffic", true, "0 0 * * * *"))), null)).getStatusCode());
    }

    private String findSchedule(List<com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ModuleStatus> modules, String id) {
        return modules.stream().filter(m -> m.module().equals(id)).findFirst().orElseThrow().schedule();
    }

    @SuppressWarnings("unchecked")
    private TaskScheduler mockScheduler() {
        TaskScheduler scheduler = mock(TaskScheduler.class);
        when(scheduler.schedule(any(Runnable.class), any(Trigger.class)))
                .thenAnswer(invocation -> mock(ScheduledFuture.class));
        return scheduler;
    }
}
