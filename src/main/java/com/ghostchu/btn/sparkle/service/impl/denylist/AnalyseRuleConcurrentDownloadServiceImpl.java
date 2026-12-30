package com.ghostchu.btn.sparkle.service.impl.denylist;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.impl.AbstractAnalyseRuleServiceImpl;
import com.ghostchu.btn.sparkle.util.IPAddressUtil;
import com.ghostchu.btn.sparkle.util.UnitConverter;
import com.google.common.hash.Hashing;
import inet.ipaddr.IPAddress;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

@Service
@Slf4j
public class AnalyseRuleConcurrentDownloadServiceImpl extends AbstractAnalyseRuleServiceImpl implements IPDenyListRuleProvider {

    @Value("${sparkle.analyse.concurrent-download-analyse.duration}")
    private long duration;
    @Value("${sparkle.analyse.concurrent-download-analyse.threshold-concurrent}")
    private double thresholdConcurrent;
    @Value("${sparkle.analyse.concurrent-download-analyse.threshold-userapps}")
    private double thresholdUserapps;
    @Autowired
    @Qualifier("stringStringRedisTemplate")
    protected RedisTemplate<String, String> redisTemplate;
    @Autowired
    private AnalyseModuleConfigService moduleConfigService;

    @Transactional(readOnly = true)
    public void analyseConcurrentDownload() {
        if (!moduleConfigService.isEnabled("concurrent-download-analyse")) {
            return;
        }
        long activeDuration = moduleConfigService.durationMillis(
                "concurrent-download-analyse", "duration", duration
        );
        double activeThresholdConcurrent = moduleConfigService.decimalValue(
                "concurrent-download-analyse", "threshold-concurrent", thresholdConcurrent
        );
        double activeThresholdUserapps = moduleConfigService.decimalValue(
                "concurrent-download-analyse", "threshold-userapps", thresholdUserapps
        );
        log.info("Performing concurrent download analysis with duration: {} ms, thresholdConcurrent: {}, thresholdUserapps: {}",
                activeDuration, activeThresholdConcurrent, activeThresholdUserapps);
        var afterTimestamp = OffsetDateTime.now().minus(activeDuration, ChronoUnit.MILLIS);
        long minConcurrent = (long) Math.ceil(activeThresholdConcurrent);
        long minUserapps = (long) Math.ceil(activeThresholdUserapps);
        StringBuilder sb = new StringBuilder();

        this.baseMapper.setLocalWorkMem(ANALYSE_HEAVY_LOCAL_WORK_MEM);
        try (var cursor = this.baseMapper.analyseConcurrentDownload(
                afterTimestamp,
                minConcurrent,
                minUserapps
        )) {
            for (var result : cursor) {
                IPAddress ip = IPAddressUtil.getIPAddress(result.getPeerIp());
                if (ip == null) {
                    continue;
                }
                if (result.getTorrentCount() >= activeThresholdConcurrent
                        && result.getUserappsCount() >= activeThresholdUserapps) {
                    if (ip.isIPv6()) {
                        ip = ip.toPrefixBlock(56);
                    }
                    sb.append("# [Sparkle3 并发下载在线分析] 过去给定时间内并发下载计数: ").append(result.getTorrentCount())
                            .append(", 标记人数: ").append(result.getUserappsCount())
                            .append(", BTN 网络发送到此 Peer 的总流量: ").append(UnitConverter.autoUnit(result.getTotalToPeerTraffic()))
                            .append(", BTN 网络从此 Peer 接收的总流量: ").append(UnitConverter.autoUnit(result.getTotalFromPeerTraffic()))
                            .append("\n")
                            .append(ip.toCompressedString()).append("\n");
                }
            }
        } catch (Exception e) {
            log.error("Error processing concurrent download analysis cursor", e);
            return;
        }

        String content = sb.toString();
        String version = Hashing.crc32c().hashString(content, StandardCharsets.UTF_8).toString();
        redisTemplate.opsForValue().set(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VALUE.getKey(), content);
        redisTemplate.opsForValue().set(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VERSION.getKey(), version);
        log.info("Concurrent download analysis completed. Result length: {}, version: {}", content.length(), version);
    }

    @Override
    public Pair<@Nullable String, @Nullable String> getGeneratedContent() {
        var value = redisTemplate.opsForValue().get(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VALUE.getKey());
        var version = redisTemplate.opsForValue().get(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VERSION.getKey());
        return Pair.of(version, value);
    }

    @Override
    public String getVersion() {
        return redisTemplate.opsForValue().get(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VERSION.getKey());
    }

    @Override
    public String getContent() {
        return  redisTemplate.opsForValue().get(RedisKeyConstant.ANALYSE_CONCURRENT_DOWNLOAD_VALUE.getKey());
    }
}
