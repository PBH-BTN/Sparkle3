package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.HomeStatisticsModels.ChartDatum;
import com.ghostchu.btn.sparkle.mapper.HomeStatisticsMapper;
import com.ghostchu.btn.sparkle.service.dto.DashboardDimensionCountDto;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class HomeStatisticsHeartbeatGeoIpTest {
    @Test
    @SuppressWarnings("unchecked")
    void combinesLegacyAndCompactLabelsAndPreservesOtherCount() {
        var mapper = mock(HomeStatisticsMapper.class);
        var catalog = new GeoIpCatalogService(Map.of("US", "美国"),
                Map.of(5128581L, new IPDB.WorldCityEntry(5128581L, "纽约", "US")), Map.of(), Set.of(), Set.of());
        when(mapper.selectCompanionGeoIpDistribution(anyInt())).thenReturn(List.of(
                row("__geo_country__:US", 4), row("纽约", 3), row("__geo__:US:5128581", 2)));
        var service = new HomeStatisticsService(mapper, mock(RedisTemplate.class, RETURNS_DEEP_STUBS),
                new ObjectMapper().findAndRegisterModules(), catalog);

        assertEquals(List.of(new ChartDatum("纽约", 5), new ChartDatum("美国", 4), new ChartDatum("Other", 1)),
                service.getCompanionStatistics().companionGeoIp().data());
    }

    private DashboardDimensionCountDto row(String name, long value) {
        var row = new DashboardDimensionCountDto();
        row.setName(name);
        row.setValue(value);
        row.setTotal(10);
        return row;
    }
}
