package com.ghostchu.btn.sparkle.autoconfig;

import io.sentry.SentryBaseEvent;
import io.sentry.SentryOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

import java.util.LinkedHashMap;

@Configuration(proxyBeanMethods = false)
public class RequestTelemetryConfig {
    @Bean
    SentryOptions.BeforeSendCallback redactSensitiveRequestFromErrors() {
        return (event, hint) -> {
            redact(event);
            return event;
        };
    }

    @Bean
    SentryOptions.BeforeSendTransactionCallback redactSensitiveRequestFromTransactions() {
        return (event, hint) -> {
            redact(event);
            return event;
        };
    }

    private static void redact(SentryBaseEvent event) {
        var request = event.getRequest();
        if (request == null) return;
        if (request.getHeaders() != null) {
            var headers = new LinkedHashMap<>(request.getHeaders());
            headers.keySet().removeIf(HttpHeaders.AUTHORIZATION::equalsIgnoreCase);
            request.setHeaders(headers);
        }
        if (request.getUrl() == null) return;
        String path = request.getUrl().split("\\?", 2)[0];
        if (path.contains("/api/ui/exports/") && path.endsWith("/download")) {
            request.setUrl(path);
            request.setQueryString(null);
        }
    }
}
