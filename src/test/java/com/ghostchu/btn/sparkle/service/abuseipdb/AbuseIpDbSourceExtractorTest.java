package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportRecordMapper;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.mapper.RuleMapper;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AbuseIpDbSourceExtractorTest {
    @Mock
    private RuleProviderRegistry ruleProviderRegistry;
    @Mock
    private RuleMapper ruleMapper;
    @Mock
    private IpTagMapper ipTagMapper;
    @Mock
    private AbuseIpDbReportRecordMapper recordMapper;
    @Mock
    private IPDBManager ipdbManager;

    private AbuseIpDbSourceExtractor extractor;

    @BeforeEach
    void setUp() {
        extractor = new AbuseIpDbSourceExtractor(
                ruleProviderRegistry, ruleMapper, ipTagMapper, recordMapper, ipdbManager
        );
    }

    @Test
    void extractsMultilineIpDenylistAndIpTagFromRuleCategoryAndSkipsExpired() {
        Rule denyRule = new Rule()
                .setId(1L)
                .setCategory("manual-ban")
                .setType("ip_denylist")
                .setContent("# header comment\n\n203.0.113.10 # inline note\n203.0.113.0/24\n203.0.113.10\n");
        Rule tagRule = new Rule()
                .setId(2L)
                .setCategory("manual-ban")
                .setType("ip_tag")
                .setContent("42");
        Rule expiredRule = new Rule()
                .setId(3L)
                .setCategory("manual-ban")
                .setType("ip_denylist")
                .setContent("198.51.100.99")
                .setEndsAt(OffsetDateTime.now(ZoneOffset.UTC).minusHours(1));

        when(ruleMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(denyRule, tagRule, expiredRule));
        when(ipTagMapper.find(42L)).thenReturn(new IpTagModels.TagInfo(
                42L, "BadIDC", "#ff0000", 1L, true, 0L, null, 7L, "IDC", null, null
        ));
        when(recordMapper.selectTagManualSubnets(eq(42L), eq(true), anyInt()))
                .thenReturn(List.of("198.51.100.5", "203.0.113.10"));
        when(recordMapper.selectTagSubscriptionSubnets(eq(42L), anyInt()))
                .thenReturn(List.of("192.0.2.8"));

        List<AbuseIpDbSourceExtractor.CandidateEntry> entries = extractor.extractFromSource(
                "RULE_CATEGORY", "manual-ban", true, true, 100
        );

        assertEquals(List.of("203.0.113.10", "203.0.113.0/24", "198.51.100.5", "192.0.2.8"),
                entries.stream().map(AbuseIpDbSourceExtractor.CandidateEntry::rawInput).toList());
        assertEquals("BadIDC", entries.get(2).tagName());
        assertEquals("IDC", entries.get(2).tagCategory());
    }

    @Test
    void extractHitIpsInCidrClampsWindowAndLimit() {
        when(recordMapper.selectHitIpsInCidr(eq("203.0.113.0/24"), any(OffsetDateTime.class), eq(500)))
                .thenReturn(List.of("203.0.113.1"));

        List<String> hits = extractor.extractHitIpsInCidr("203.0.113.0/24", 9999, 9999);
        assertEquals(List.of("203.0.113.1"), hits);
        verify(recordMapper).selectHitIpsInCidr(eq("203.0.113.0/24"), any(OffsetDateTime.class), eq(500));
    }
}
