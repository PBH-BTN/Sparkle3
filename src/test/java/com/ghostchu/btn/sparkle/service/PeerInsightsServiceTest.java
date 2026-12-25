package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.PeerInsightsModels.SwarmPeerInsightsResponse;
import com.ghostchu.btn.sparkle.mapper.PeerInsightsMapper;
import com.ghostchu.btn.sparkle.service.dto.PeerVersionSnapshotRow;
import com.ghostchu.btn.sparkle.service.dto.TorrentPointRow;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PeerInsightsServiceTest {

    @Test
    void swarmInsightsPreservesTopFiftyPerBucketAcrossRotatingTorrents() throws Exception {
        PeerInsightsMapper mapper = mock(PeerInsightsMapper.class);
        AnalyseModuleConfigService configService = mock(AnalyseModuleConfigService.class);
        when(configService.isEnabled(PeerInsightsService.SWARM_MODULE_ID)).thenReturn(true);
        when(mapper.selectLatestPeerVersions("SWARM", 1))
                .thenReturn(new PeerVersionSnapshotRow().setIpv4Peers(1000L).setIpv6Peers(500L));

        OffsetDateTime olderBucket = OffsetDateTime.of(2026, 12, 19, 12, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime latestBucket = OffsetDateTime.of(2026, 12, 25, 12, 0, 0, 0, ZoneOffset.UTC);
        List<TorrentPointRow> rows = new ArrayList<>();
        // Older bucket has 50 high-peak torrents (IDs 1001..1050, peer counts 2000..1951).
        for (int i = 0; i < 50; i++) {
            rows.add(new TorrentPointRow()
                    .setBucket(olderBucket)
                    .setTorrentId(1001L + i)
                    .setPeerCount(2000L - i));
        }
        // Latest bucket has 50 different active torrents (IDs 2001..2050, peer counts 500..451).
        for (int i = 0; i < 50; i++) {
            rows.add(new TorrentPointRow()
                    .setBucket(latestBucket)
                    .setTorrentId(2001L + i)
                    .setPeerCount(500L - i));
        }
        when(mapper.selectTorrentPoints(7, 6)).thenReturn(rows);

        PeerInsightsService service = new PeerInsightsService(mapper, configService);
        SwarmPeerInsightsResponse response = service.swarmInsights(7);

        assertTrue(response.enabled());
        assertEquals(2, response.categories().size());
        assertEquals(100, response.series().size());

        long nonZeroInOlderBucket = response.series().stream()
                .filter(series -> series.values().get(0) > 0)
                .count();
        long nonZeroInLatestBucket = response.series().stream()
                .filter(series -> series.values().get(1) > 0)
                .count();
        assertEquals(50, nonZeroInOlderBucket);
        assertEquals(50, nonZeroInLatestBucket);
        assertEquals("1001", response.series().get(0).torrentId());
        assertEquals("2001", response.series().get(50).torrentId());
    }

    @Test
    void swarmInsightsCapsEachBucketAtTopFiftyByPeerCountThenTorrentId() throws Exception {
        PeerInsightsMapper mapper = mock(PeerInsightsMapper.class);
        AnalyseModuleConfigService configService = mock(AnalyseModuleConfigService.class);
        when(configService.isEnabled(PeerInsightsService.SWARM_MODULE_ID)).thenReturn(true);
        when(mapper.selectLatestPeerVersions("SWARM", 1)).thenReturn(null);

        OffsetDateTime bucket = OffsetDateTime.of(2026, 12, 25, 12, 0, 0, 0, ZoneOffset.UTC);
        List<TorrentPointRow> rows = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            rows.add(new TorrentPointRow()
                    .setBucket(bucket)
                    .setTorrentId((long) i)
                    .setPeerCount(i <= 10 ? 100L : 200L - i));
        }
        when(mapper.selectTorrentPoints(1, 1)).thenReturn(rows);

        PeerInsightsService service = new PeerInsightsService(mapper, configService);
        SwarmPeerInsightsResponse response = service.swarmInsights(1);

        assertEquals(50, response.series().size());
        assertEquals("11", response.series().get(0).torrentId());
        assertEquals(189L, response.series().get(0).values().get(0));
    }
}
