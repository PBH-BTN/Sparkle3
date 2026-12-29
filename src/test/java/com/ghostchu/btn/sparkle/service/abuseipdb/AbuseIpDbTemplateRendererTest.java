package com.ghostchu.btn.sparkle.service.abuseipdb;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AbuseIpDbTemplateRendererTest {
    private final AbuseIpDbTemplateRenderer renderer = new AbuseIpDbTemplateRenderer();

    @Test
    void rendersPlaceholdersAndCleansControlCharacters() {
        AbuseIpDbTemplateRenderer.TemplateContext ctx = new AbuseIpDbTemplateRenderer.TemplateContext(
                "203.0.113.42", "RULE_PROVIDER", "ProgressCheatBlocker", "cheat",
                "", "", 15, "24h", 4,
                List.of("ProgressCheatBlocker"), List.of("BadClient\r\n1.0"),
                "AS64512", "CN",
                OffsetDateTime.of(2026, 12, 28, 1, 0, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 12, 29, 0, 0, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 12, 29, 0, 5, 0, 0, ZoneOffset.UTC)
        );
        String rendered = renderer.render(
                "IP {{ip}} via {{ruleName}} ({{banCount}}/{{distinctApps}}) {{topClients}} {{unknown}}",
                ctx
        );
        assertEquals("IP 203.0.113.42 via ProgressCheatBlocker (15/4) BadClient 1.0", rendered);
        assertFalse(rendered.contains("\n"));
        assertFalse(rendered.contains("{{"));
    }

    @Test
    void truncatesOverlongCommentsTo1024Characters() {
        String longTemplate = "A".repeat(1500);
        String sanitized = AbuseIpDbTemplateRenderer.sanitize(longTemplate);
        assertEquals(AbuseIpDbTemplateRenderer.MAX_COMMENT_LENGTH, sanitized.length());
        assertTrue(sanitized.endsWith("…"));
    }

    @Test
    void rendersSamplePreviewWithoutLeftoverTokens() {
        String rendered = renderer.renderSample(AbuseIpDbSettingsService.DEFAULT_TEMPLATE_TEXT);
        assertFalse(rendered.isBlank());
        assertFalse(rendered.contains("{{"));
        assertTrue(rendered.contains("ProgressCheatBlocker"));
    }
}
