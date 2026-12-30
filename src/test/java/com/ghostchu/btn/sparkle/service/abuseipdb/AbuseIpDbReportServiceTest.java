package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.BulkPreviewResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.ManualBulkRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.ManualSingleReportRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.ManualSingleReportResponse;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportBatch;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportRecord;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportBatchMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportPolicyMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportRecordMapper;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import inet.ipaddr.IPAddress;
import inet.ipaddr.IPAddressString;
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
class AbuseIpDbReportServiceTest {
    @Mock
    private AbuseIpDbSettingsService settingsService;
    @Mock
    private AbuseIpDbClient client;
    @Mock
    private AbuseIpDbSourceExtractor sourceExtractor;
    @Mock
    private AbuseIpDbReportTemplateMapper templateMapper;
    @Mock
    private AbuseIpDbReportPolicyMapper policyMapper;
    @Mock
    private AbuseIpDbReportBatchMapper batchMapper;
    @Mock
    private AbuseIpDbReportRecordMapper recordMapper;
    @Mock
    private IpTagMapper ipTagMapper;
    @Mock
    private TaskStatusService taskStatusService;

    private AbuseIpDbReportService service;

    @BeforeEach
    void setUp() {
        AbuseIpDbTemplateRenderer renderer = new AbuseIpDbTemplateRenderer();
        service = new AbuseIpDbReportService(
                settingsService, client, renderer, sourceExtractor,
                templateMapper, policyMapper, batchMapper, recordMapper,
                ipTagMapper, new ObjectMapper(), taskStatusService
        );
        lenient().doAnswer(invocation -> {
            AbuseIpDbReportBatch batch = invocation.getArgument(0);
            batch.setId(101L);
            return 1;
        }).when(batchMapper).insert(any(AbuseIpDbReportBatch.class));
        lenient().doAnswer(invocation -> {
            AbuseIpDbReportRecord record = invocation.getArgument(0);
            record.setId(202L);
            return 1;
        }).when(recordMapper).insert(any(AbuseIpDbReportRecord.class));
        lenient().when(sourceExtractor.loadAllowlistBlocks()).thenReturn(List.of());
        lenient().when(sourceExtractor.isAllowlisted(any(), any())).thenReturn(false);
        lenient().when(sourceExtractor.buildContext(any(), any(), anyInt())).thenAnswer(invocation -> {
            IpScope scope = invocation.getArgument(1);
            return new AbuseIpDbTemplateRenderer.TemplateContext(
                    scope.normalizedAddress(), "MANUAL", "", "", "", "",
                    5, "24h", 2, List.of("ProgressCheatBlocker"), List.of("FakeClient"),
                    "AS64512", "CN", null, null, OffsetDateTime.now(ZoneOffset.UTC)
            );
        });
    }

    private AbuseIpDbSettingsService.Settings settings(boolean dryRun) {
        return new AbuseIpDbSettingsService.Settings(
                "secret-key", true, 90, 3600, 3000,
                true, dryRun, 24, true, false, 200, false,
                "0 0 */6 * * *", 50, List.of(19), AbuseIpDbSettingsService.DEFAULT_TEMPLATE_TEXT
        );
    }

    @Test
    void manualSingleDryRunDoesNotCallUpstream() throws Exception {
        when(settingsService.get()).thenReturn(settings(true));
        when(recordMapper.countActiveSince(eq("8.8.8.8"), any())).thenReturn(0L);

        ManualSingleReportResponse resp = service.submitManualSingle(
                new ManualSingleReportRequest("8.8.8.8", List.of(15, 19), "Observed abuse on {{ip}}", null, false),
                1L
        );
        assertEquals("DRY_RUN", resp.record().status());
        assertEquals("Observed abuse on 8.8.8.8", resp.record().comment());
        assertTrue(resp.batch().dryRun());
        verifyNoInteractions(client);
    }

    @Test
    void manualSingleSkipsAllowlistAndCooldown() throws Exception {
        when(settingsService.get()).thenReturn(settings(false));
        IPAddress block = new IPAddressString("8.8.8.0/24").getAddress();
        when(sourceExtractor.loadAllowlistBlocks()).thenReturn(List.of(block));
        when(sourceExtractor.isAllowlisted(any(), eq(List.of(block)))).thenReturn(true);

        ManualSingleReportResponse allowResp = service.submitManualSingle(
                new ManualSingleReportRequest("8.8.8.8", List.of(19), "test", null, false),
                1L
        );
        assertEquals("SKIPPED_ALLOWLIST", allowResp.record().status());

        when(sourceExtractor.isAllowlisted(any(), any())).thenReturn(false);
        when(recordMapper.countActiveSince(eq("8.8.4.4"), any())).thenReturn(1L);

        ManualSingleReportResponse coolResp = service.submitManualSingle(
                new ManualSingleReportRequest("8.8.4.4", List.of(19), "test", null, false),
                1L
        );
        assertEquals("SKIPPED_COOLDOWN", coolResp.record().status());
        verifyNoInteractions(client);
    }

    @Test
    void manualSingleSubmitsWhenReady() throws Exception {
        when(settingsService.get()).thenReturn(settings(false));
        when(recordMapper.countActiveSince(eq("1.1.1.1"), any())).thenReturn(0L);
        when(client.report(eq("1.1.1.1"), eq(List.of(15, 19)), eq("Manual reason"), any(), eq("secret-key"), eq(3000)))
                .thenReturn(AbuseIpDbClient.ReportCallResult.ok(200,
                        new AbuseIpDbClient.RateLimitSnapshot(1000, 999, null, null, OffsetDateTime.now(ZoneOffset.UTC))));

        ManualSingleReportResponse resp = service.submitManualSingle(
                new ManualSingleReportRequest("1.1.1.1", List.of(19, 15), "Manual reason", null, false),
                7L
        );
        assertEquals("SUBMITTED", resp.record().status());
        assertEquals(999, resp.batch().rateLimitRemaining());
    }

    @Test
    void bulkPreviewClassifiesMixedInputsAndNeverExpandsCidr() throws Exception {
        when(settingsService.get()).thenReturn(settings(true));
        IPAddress allow = new IPAddressString("9.9.9.9/32").getAddress();
        when(sourceExtractor.loadAllowlistBlocks()).thenReturn(List.of(allow));
        when(sourceExtractor.isAllowlisted(argThat(s -> s != null && "9.9.9.9".equals(s.normalizedAddress())), any()))
                .thenReturn(true);
        when(recordMapper.countActiveSince(eq("8.8.8.8"), any())).thenReturn(1L);
        when(recordMapper.countActiveSince(eq("1.1.1.1"), any())).thenReturn(0L);

        BulkPreviewResponse preview = service.previewManualBulk(new ManualBulkRequest(
                "MANUAL",
                "1.1.1.1\n8.8.8.8\n9.9.9.9\n10.0.0.1\n1.2.3.0/24\nnot-an-ip",
                null, false, false, List.of(19), "Abuse from {{ip}}", false, 24, false
        ));
        assertEquals(6, preview.totalCount());
        assertEquals(1, preview.readyCount());
        assertEquals(1, preview.skippedCooldown());
        assertEquals(1, preview.skippedAllowlist());
        assertEquals(1, preview.skippedNonPublic());
        assertEquals(1, preview.skippedCidr());
        assertEquals(1, preview.invalidCount());
        assertEquals("Abuse from 1.1.1.1", preview.sampleComment());
    }

    @Test
    void bulkPreviewExtractsHitIpsFromCidrAndPopulatesSampleComment() throws Exception {
        when(settingsService.get()).thenReturn(settings(true));
        when(sourceExtractor.extractHitIpsInCidr(eq("1.1.1.0/24"), eq(48), anyInt()))
                .thenReturn(List.of("1.1.1.10", "1.1.1.20"));
        when(sourceExtractor.extractHitIpsInCidr(eq("8.8.8.0/24"), eq(48), anyInt()))
                .thenReturn(List.of());
        when(recordMapper.countActiveSince(anyString(), any())).thenReturn(0L);

        BulkPreviewResponse preview = service.previewManualBulk(new ManualBulkRequest(
                "MANUAL",
                "1.1.1.0/24\n8.8.8.0/24\n1.1.1.10",
                null, false, false, List.of(19), "Ban {{ip}} ({{banWindow}})", false, 48, true
        ));
        assertEquals(3, preview.totalCount());
        assertEquals(2, preview.readyCount());
        assertEquals(1, preview.skippedCidr());
        assertEquals("Ban 1.1.1.10 (24h)", preview.sampleComment());
        assertTrue(preview.items().stream()
                .filter(i -> "READY".equals(i.status()))
                .allMatch(i -> "Extracted from 1.1.1.0/24".equals(i.reason())));
        assertTrue(preview.items().stream()
                .anyMatch(i -> "SKIPPED_CIDR".equals(i.status())
                        && "8.8.8.0/24".equals(i.ip())
                        && "No ban hits in CIDR within 48h window".equals(i.reason())));

        BulkPreviewResponse emptyReady = service.previewManualBulk(new ManualBulkRequest(
                "MANUAL",
                "8.8.8.0/24",
                null, false, false, List.of(19), "Sample {{ip}}", false, 48, true
        ));
        assertEquals(0, emptyReady.readyCount());
        assertNotNull(emptyReady.sampleComment());
        assertFalse(emptyReady.sampleComment().contains("{{ip}}"));
    }

    @Test
    void buildBulkCsvEscapesCommasAndQuotes() {
        AbuseIpDbReportRecord rec = new AbuseIpDbReportRecord()
                .setIp("1.1.1.1")
                .setCategoriesJson("[15,19]")
                .setComment("Abuse, \"quoted\" peer");
        String csv = AbuseIpDbReportService.buildBulkCsv(
                List.of(rec),
                OffsetDateTime.of(2026, 12, 29, 0, 0, 0, 0, ZoneOffset.UTC)
        );
        assertTrue(csv.startsWith("IP,Categories,ReportDate,Comment\r\n"));
        assertTrue(csv.contains("\"15,19\""));
        assertTrue(csv.contains("\"Abuse, \"\"quoted\"\" peer\""));
    }
}
