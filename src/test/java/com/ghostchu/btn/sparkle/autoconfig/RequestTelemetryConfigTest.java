package com.ghostchu.btn.sparkle.autoconfig;

import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.protocol.Request;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RequestTelemetryConfigTest {
    @Test
    void redactsAuthorizationRegardlessOfCaseAndStillRedactsExportCredentials() {
        var event = new SentryEvent();
        var request = new Request();
        request.setUrl("https://example.invalid/api/ui/exports/123/download?token=example");
        request.setQueryString("token=example");
        request.setHeaders(Map.of("authorization", "Bearer example", "Accept", "text/csv"));
        event.setRequest(request);

        new RequestTelemetryConfig().redactSensitiveRequestFromErrors().execute(event, new Hint());

        assertEquals(Map.of("Accept", "text/csv"), request.getHeaders());
        assertEquals("https://example.invalid/api/ui/exports/123/download", request.getUrl());
        assertNull(request.getQueryString());
    }
}
