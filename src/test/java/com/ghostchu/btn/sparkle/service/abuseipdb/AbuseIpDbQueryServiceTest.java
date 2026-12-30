package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.AbuseIpDbReportView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.AbuseIpDbView;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AbuseIpDbQueryServiceTest {
    @Mock
    private AbuseIpDbSettingsService settingsService;
    @Mock
    private AbuseIpDbClient client;
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private AbuseIpDbQueryService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new AbuseIpDbQueryService(settingsService, client, redisTemplate, objectMapper);
    }

    private AbuseIpDbSettingsService.Settings settings(String apiKey, boolean queryEnabled) {
        return new AbuseIpDbSettingsService.Settings(
                apiKey, queryEnabled, 90, 3600, 3000,
                false, true, 24, true, false, 200, false,
                "0 0 */6 * * *", 50, List.of(19), AbuseIpDbSettingsService.DEFAULT_TEMPLATE_TEXT
        );
    }

    @Test
    void returnsNullWhenApiKeyMissingOrDisabled() throws Exception {
        IpScope scope = IpScope.parse("8.8.8.8");
        when(settingsService.get()).thenReturn(settings("", true));
        assertNull(service.lookup(scope));

        when(settingsService.get()).thenReturn(settings("key", false));
        assertNull(service.lookup(scope));
        verifyNoInteractions(client);
    }

    @Test
    void skipsCidrAndNonPublicAddressesWithoutRemoteCall() throws Exception {
        when(settingsService.get()).thenReturn(settings("key", true));

        AbuseIpDbView cidr = service.lookup(IpScope.parse("8.8.8.0/24"));
        assertNotNull(cidr);
        assertEquals("SKIPPED_CIDR", cidr.status());

        AbuseIpDbView priv = service.lookup(IpScope.parse("192.168.1.1"));
        assertNotNull(priv);
        assertEquals("SKIPPED_NON_PUBLIC", priv.status());

        verifyNoInteractions(client);
    }

    @Test
    void fetchesAndCachesAvailableResult() throws Exception {
        when(settingsService.get()).thenReturn(settings("secret", true));
        when(valueOps.get(anyString())).thenReturn(null);
        OffsetDateTime reportTime = OffsetDateTime.now(ZoneOffset.UTC).minusHours(2);
        AbuseIpDbClient.CheckPayload payload = new AbuseIpDbClient.CheckPayload(
                "8.8.8.8", 42, 12, 5, OffsetDateTime.now(ZoneOffset.UTC),
                "Data Center/Web Hosting/Transit", "Example ISP", "example.com",
                List.of("host.example.com"), "US", false, false,
                List.of(new AbuseIpDbClient.ReportEntry(
                        reportTime, "Observed bad peer", List.of(15, 19), "DE", "Germany"
                ))
        );
        when(client.check("8.8.8.8", 90, "secret", 3000))
                .thenReturn(AbuseIpDbClient.CheckCallResult.ok(payload, null));

        AbuseIpDbView view = service.lookup(IpScope.parse("8.8.8.8"));
        assertNotNull(view);
        assertEquals("AVAILABLE", view.status());
        assertEquals(42, view.abuseConfidenceScore());
        assertEquals(12, view.totalReports());
        assertFalse(view.cached());
        assertEquals(1, view.reports().size());
        AbuseIpDbReportView report = view.reports().get(0);
        assertEquals(List.of(15, 19), report.categories());
        assertEquals("Observed bad peer", report.comment());
        assertEquals("DE", report.reporterCountryCode());
        assertEquals("Germany", report.reporterCountryName());
        assertEquals(reportTime.toInstant(), report.reportedAt().toInstant());
        verify(valueOps).set(contains("sparkle:ip-query:abuseipdb:v2:8.8.8.8:90"), anyString(), eq(Duration.ofSeconds(3600)));
    }

    @Test
    void returnsCachedResultWithoutCallingClient() throws Exception {
        when(settingsService.get()).thenReturn(settings("secret", true));
        OffsetDateTime reportTime = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1);
        AbuseIpDbView cached = new AbuseIpDbView(
                "AVAILABLE", "1.1.1.1", 0, 1, 1, reportTime, "CDN", "Cloudflare",
                "cloudflare.com", List.of(), "US", true, false, 90, false, OffsetDateTime.now(ZoneOffset.UTC),
                List.of(new AbuseIpDbReportView(reportTime, List.of(19), "Cached report", "JP", "Japan"))
        );
        when(valueOps.get(anyString())).thenReturn(objectMapper.writeValueAsString(cached));

        AbuseIpDbView view = service.lookup(IpScope.parse("1.1.1.1"));
        assertNotNull(view);
        assertEquals("AVAILABLE", view.status());
        assertTrue(view.cached());
        assertEquals(1, view.reports().size());
        assertEquals("Cached report", view.reports().get(0).comment());
        assertEquals(List.of(19), view.reports().get(0).categories());
        assertEquals("JP", view.reports().get(0).reporterCountryCode());
        verifyNoInteractions(client);
    }

    @Test
    void degradesGracefullyOnRateLimitAndFailure() throws Exception {
        when(settingsService.get()).thenReturn(settings("secret", true));
        when(valueOps.get(anyString())).thenReturn(null);
        when(client.check("8.8.4.4", 90, "secret", 3000))
                .thenReturn(AbuseIpDbClient.CheckCallResult.rateLimited(null));

        AbuseIpDbView limited = service.lookup(IpScope.parse("8.8.4.4"));
        assertNotNull(limited);
        assertEquals("RATE_LIMITED", limited.status());
        verify(valueOps).set(contains("8.8.4.4:90"), anyString(), eq(Duration.ofSeconds(60)));

        when(client.check("9.9.9.9", 90, "secret", 3000))
                .thenReturn(AbuseIpDbClient.CheckCallResult.failed("Upstream timeout", null));

        AbuseIpDbView unavailable = service.lookup(IpScope.parse("9.9.9.9"));
        assertNotNull(unavailable);
        assertEquals("UNAVAILABLE", unavailable.status());
    }
}
