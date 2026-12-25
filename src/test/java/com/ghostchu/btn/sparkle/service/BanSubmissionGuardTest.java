package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.BlockedTarget;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.Fingerprint;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.Target;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.TargetObservation;
import com.ghostchu.btn.sparkle.service.BanSubmissionGuard.Candidate;
import com.ghostchu.btn.sparkle.service.BanSubmissionGuard.Settings;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BanSubmissionGuardTest {
    private OffsetDateTime expectedCutoff() {
        return OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS).minusDays(6);
    }

    private Candidate candidate(OffsetDateTime banAt, int port) {
        var ban = new BtnBan();
        ban.setPeerIp("123.202.216.28");
        ban.setPeerPort(port);
        ban.setTorrentIdentifier("torrent-2035451");
        ban.setModule("ProgressCheatBlocker");
        ban.setRule("已达到下载过量最大限制");
        return new Candidate(ban, InetAddress.ofLiteral("123.202.216.28"), banAt);
    }

    @Test
    void filterIgnoresPeerPortAndSuppressesBurstEntriesAboveAllowedQuota() {
        var mapper = mock(BanSubmissionGuardMapper.class);
        var guard = new BanSubmissionGuard(mapper, mock(BtnRuntimeConfigService.class));
        var now = OffsetDateTime.of(2026, 12, 26, 4, 50, 10, 0, ZoneOffset.UTC);
        var settings = new Settings(900_000L, 3_600_000L, 3, 7, true);

        var c1 = candidate(now.minusSeconds(25), 54570);
        var c2 = candidate(now.minusSeconds(20), 57766);
        var c3 = candidate(now.minusSeconds(15), 52626);
        var c4 = candidate(now.minusSeconds(10), 51916);
        var c5 = candidate(now.minusSeconds(5), 55180);
        var oldBackfill = candidate(now.minusHours(2), 56218);

        when(mapper.insertFingerprints(anyList())).thenAnswer(invocation -> {
            List<Fingerprint> rows = invocation.getArgument(0);
            return rows.stream().map(Fingerprint::hash).toList();
        });
        when(mapper.observe(eq(14517L), anyList(), eq(now), any(), eq(now.minusHours(1)), eq(3), eq(true)))
                .thenAnswer(invocation -> {
                    List<Target> targets = invocation.getArgument(1);
                    assertEquals(1, targets.size());
                    Target target = targets.getFirst();
                    assertEquals(55180, target.port());
                    assertEquals(now.minusSeconds(5), target.latest());
                    assertEquals(5L, target.additionalEntries());
                    assertEquals(5, target.activeEntries());
                    return List.of(new TargetObservation(target.hash(), 5L, true, 2));
                });

        var accepted = guard.filter(14517L, List.of(c5, c2, oldBackfill, c4, c1, c3), now, settings);

        assertEquals(List.of(c2, oldBackfill, c1), accepted);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BlockedTarget>> suppressedCaptor = ArgumentCaptor.forClass(List.class);
        verify(mapper).recordSuppressed(eq(14517L), suppressedCaptor.capture());
        assertEquals(1, suppressedCaptor.getValue().size());
        assertEquals(3L, suppressedCaptor.getValue().getFirst().count());
    }

    @Test
    void cleanupExpiresTargetsOutsideTheSevenUtcDayWindow() {
        var mapper = mock(BanSubmissionGuardMapper.class);
        var guard = new BanSubmissionGuard(mapper, mock(BtnRuntimeConfigService.class));
        var earliestCutoff = expectedCutoff();

        guard.cleanup();

        var latestCutoff = expectedCutoff();
        var eventCutoff = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(mapper).deleteReplayDaysBeforeBatch(any(), anyInt());
        verify(mapper).deleteExpiredTargets(eventCutoff.capture(), anyInt());
        assertFalse(eventCutoff.getValue().isBefore(earliestCutoff));
        assertFalse(eventCutoff.getValue().isAfter(latestCutoff));
    }
}
