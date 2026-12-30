package com.ghostchu.btn.sparkle.service.impl.denylist;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.mapper.AnalyseRuleMapper;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseConcurrentDownloadResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseMassDownloadResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseOverDownloadedCandidate;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseOverDownloadedResult;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyseRuleTwoStageServiceTest {

    @SuppressWarnings("unchecked")
    private RedisTemplate<String, String> mockRedis(ValueOperations<String, String> valueOps) {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        return redis;
    }

    @Test
    void massDownloadRunsTwoStageQueriesAndSetsLocalWorkMem() {
        AnalyseMassDownloadServiceImpl service = new AnalyseMassDownloadServiceImpl();
        AnalyseRuleMapper mapper = mock(AnalyseRuleMapper.class);
        AnalyseModuleConfigService config = mock(AnalyseModuleConfigService.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "moduleConfigService", config);
        ReflectionTestUtils.setField(service, "redisTemplate", mockRedis(valueOps));
        ReflectionTestUtils.setField(service, "duration", 86_400_000L);
        ReflectionTestUtils.setField(service, "ipv4Prefix", 32);
        ReflectionTestUtils.setField(service, "ipv6Prefix", 56);
        ReflectionTestUtils.setField(service, "thresholdDownload", 10_000L);

        when(config.isEnabled("mass-download-monitor")).thenReturn(true);
        when(config.durationMillis(eq("mass-download-monitor"), eq("duration"), anyLong())).thenReturn(86_400_000L);
        when(config.integerValue(eq("mass-download-monitor"), eq("ipv4-prefix"), anyInt())).thenReturn(32);
        when(config.integerValue(eq("mass-download-monitor"), eq("ipv6-prefix"), anyInt())).thenReturn(56);
        when(config.longValue(eq("mass-download-monitor"), eq("threshold-download"), anyLong())).thenReturn(10_000L);

        when(mapper.analyseMassDownloadCandidates(any(), any(), eq(32), eq(56), eq(BigInteger.valueOf(10_000L))))
                .thenReturn(List.of("192.0.2.1", "2001:db8::/56", "0.0.0.0"));

        AnalyseMassDownloadResult v4Result = new AnalyseMassDownloadResult();
        v4Result.setPeerIpCidr("192.0.2.1");
        v4Result.setDownloadBytes("20000");
        v4Result.setReporterCount(3L);
        v4Result.setConnectionCount(5L);
        v4Result.setTorrentCount(2L);
        v4Result.setLatestSeenAt(OffsetDateTime.of(2026, 12, 30, 0, 0, 0, 0, ZoneOffset.UTC));
        when(mapper.analyseMassDownloadByRange(
                eq("192.0.2.1"), eq("192.0.2.1"), eq("192.0.2.1"),
                any(), any(), eq(BigInteger.valueOf(10_000L))
        )).thenReturn(v4Result);
        when(mapper.analyseMassDownloadByRange(
                eq("2001:db8::/56"), eq("2001:db8::"), eq("2001:db8::ff:ffff:ffff:ffff:ffff"),
                any(), any(), eq(BigInteger.valueOf(10_000L))
        )).thenReturn(null);

        service.analyseMassDownload();

        verify(mapper).setLocalWorkMem("32MB");
        verify(mapper).analyseMassDownloadByRange(
                eq("192.0.2.1"), eq("192.0.2.1"), eq("192.0.2.1"),
                any(), any(), eq(BigInteger.valueOf(10_000L))
        );
        verify(mapper).analyseMassDownloadByRange(
                eq("2001:db8::/56"), eq("2001:db8::"), eq("2001:db8::ff:ffff:ffff:ffff:ffff"),
                any(), any(), eq(BigInteger.valueOf(10_000L))
        );
        verify(valueOps).set(
                eq(RedisKeyConstant.ANALYSE_MASS_DOWNLOAD_VALUE.getKey()),
                argThat(content -> content.contains("192.0.2.1") && !content.contains("2001:db8::/56"))
        );
    }

    @Test
    void overDownloadRunsTwoStageQueriesAndFormatsViolations() {
        AnalyseRuleOverDownloadServiceImpl service = new AnalyseRuleOverDownloadServiceImpl();
        AnalyseRuleMapper mapper = mock(AnalyseRuleMapper.class);
        AnalyseModuleConfigService config = mock(AnalyseModuleConfigService.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "moduleConfigService", config);
        ReflectionTestUtils.setField(service, "redisTemplate", mockRedis(valueOps));
        ReflectionTestUtils.setField(service, "duration", 432_000_000L);
        ReflectionTestUtils.setField(service, "thresholdRatio", 3.2);
        ReflectionTestUtils.setField(service, "thresholdTraffic", 1000L);

        when(config.isEnabled("overdownload-analyse")).thenReturn(true);
        when(config.durationMillis(eq("overdownload-analyse"), eq("duration"), anyLong())).thenReturn(432_000_000L);
        when(config.decimalValue(eq("overdownload-analyse"), eq("threshold-ratio"), anyDouble())).thenReturn(3.2);
        when(config.longValue(eq("overdownload-analyse"), eq("threshold-traffic"), anyLong())).thenReturn(1000L);

        when(mapper.analyseOverDownloadedCandidates(any(), eq(1000L)))
                .thenReturn(List.of(new AnalyseOverDownloadedCandidate("198.51.100.7", 42L)));

        AnalyseOverDownloadedResult entry = new AnalyseOverDownloadedResult();
        entry.setPeerIp("198.51.100.7");
        entry.setTorrentId(42L);
        entry.setTotalFromPeerTraffic(100L);
        entry.setTotalToPeerTraffic(5000L);
        entry.setTorrentSize(1000L);
        entry.setPureToPeerTraffic(4900L);

        when(mapper.analyseOverDownloadedByCandidate(
                eq("198.51.100.7"), eq("198.51.100.7"), eq("198.51.100.7"),
                eq(42L), any(), eq(1000L), eq(3.2)
        )).thenReturn(entry);

        service.analyseOverDownload();

        verify(mapper).setLocalWorkMem("32MB");
        verify(valueOps).set(
                eq(RedisKeyConstant.ANALYSE_OVER_DOWNLOAD_VOTE_VALUE.getKey()),
                argThat(content -> content.contains("198.51.100.7") && content.contains("490.00%"))
        );
    }

    @Test
    void concurrentDownloadRunsTwoStageQueriesAndSortsMatches() {
        AnalyseRuleConcurrentDownloadServiceImpl service = new AnalyseRuleConcurrentDownloadServiceImpl();
        AnalyseRuleMapper mapper = mock(AnalyseRuleMapper.class);
        AnalyseModuleConfigService config = mock(AnalyseModuleConfigService.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "moduleConfigService", config);
        ReflectionTestUtils.setField(service, "redisTemplate", mockRedis(valueOps));
        ReflectionTestUtils.setField(service, "duration", 28_800_000L);
        ReflectionTestUtils.setField(service, "thresholdConcurrent", 80.0);
        ReflectionTestUtils.setField(service, "thresholdUserapps", 3.0);

        when(config.isEnabled("concurrent-download-analyse")).thenReturn(true);
        when(config.durationMillis(eq("concurrent-download-analyse"), eq("duration"), anyLong())).thenReturn(28_800_000L);
        when(config.decimalValue(eq("concurrent-download-analyse"), eq("threshold-concurrent"), anyDouble())).thenReturn(80.0);
        when(config.decimalValue(eq("concurrent-download-analyse"), eq("threshold-userapps"), anyDouble())).thenReturn(3.0);

        when(mapper.analyseConcurrentDownloadCandidates(any(), eq(80L)))
                .thenReturn(List.of("192.0.2.10", "2001:db8::/56"));

        AnalyseConcurrentDownloadResult low = new AnalyseConcurrentDownloadResult();
        low.setPeerIp("192.0.2.10");
        low.setTorrentCount(85L);
        low.setUserappsCount(4L);
        low.setTotalToPeerTraffic(1000L);
        low.setTotalFromPeerTraffic(100L);

        AnalyseConcurrentDownloadResult high = new AnalyseConcurrentDownloadResult();
        high.setPeerIp("2001:db8::/56");
        high.setTorrentCount(120L);
        high.setUserappsCount(6L);
        high.setTotalToPeerTraffic(2000L);
        high.setTotalFromPeerTraffic(200L);

        when(mapper.analyseConcurrentDownloadByRange(
                eq("192.0.2.10"), eq("192.0.2.10"), eq("192.0.2.10"), any(), eq(80L), eq(3L)
        )).thenReturn(low);
        when(mapper.analyseConcurrentDownloadByRange(
                eq("2001:db8::/56"), eq("2001:db8::"), eq("2001:db8::ff:ffff:ffff:ffff:ffff"), any(), eq(80L), eq(3L)
        )).thenReturn(high);

        service.analyseConcurrentDownload();

        verify(mapper).setLocalWorkMem("32MB");
        verify(valueOps).set(
                eq(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VALUE.getKey()),
                argThat(content -> {
                    int highIdx = content.indexOf("2001:db8::/56");
                    int lowIdx = content.indexOf("192.0.2.10");
                    assertTrue(highIdx >= 0 && lowIdx >= 0);
                    return highIdx < lowIdx;
                })
        );
    }
}
