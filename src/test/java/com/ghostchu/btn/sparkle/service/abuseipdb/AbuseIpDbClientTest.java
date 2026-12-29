package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AbuseIpDbClientTest {
    private HttpServer server;
    private AbuseIpDbClient client;
    private final AtomicReference<String> lastQuery = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String body = """
                {
                  "data": {
                    "ipAddress": "203.0.113.5",
                    "abuseConfidenceScore": 55,
                    "totalReports": 2,
                    "numDistinctUsers": 2,
                    "lastReportedAt": "2026-12-23T10:01:16+00:00",
                    "usageType": "Data Center/Web Hosting/Transit",
                    "isp": "Example ISP",
                    "domain": "example.com",
                    "hostnames": ["host.example.com"],
                    "countryCode": "US",
                    "isWhitelisted": false,
                    "isTor": false,
                    "reports": [
                      {
                        "reportedAt": "2026-12-23T10:01:16+00:00",
                        "comment": "Port scan detected",
                        "categories": [14, 15],
                        "reporterCountryCode": "DE",
                        "reporterCountryName": "Germany"
                      },
                      {
                        "reportedAt": "2026-12-20T05:00:00+00:00",
                        "comment": "",
                        "categories": [19],
                        "reporterCountryCode": "CN",
                        "reporterCountryName": "China"
                      }
                    ]
                  }
                }
                """;
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        server.createContext("/api/v2/check", exchange -> {
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new AbuseIpDbClient(HttpClient.newHttpClient(), new ObjectMapper(), null, baseUrl);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void defaultCheckRequestsVerboseAndParsesReports() {
        AbuseIpDbClient.CheckCallResult result = client.check("203.0.113.5", 90, "key", 3000);

        assertTrue(result.success());
        assertEquals("ipAddress=203.0.113.5&maxAgeInDays=90&verbose", lastQuery.get());
        AbuseIpDbClient.CheckPayload payload = result.payload();
        assertNotNull(payload);
        assertEquals(2, payload.reports().size());

        AbuseIpDbClient.ReportEntry first = payload.reports().get(0);
        assertEquals("Port scan detected", first.comment());
        assertEquals(List.of(14, 15), first.categories());
        assertEquals("DE", first.reporterCountryCode());
        assertEquals("Germany", first.reporterCountryName());
        assertNotNull(first.reportedAt());

        AbuseIpDbClient.ReportEntry second = payload.reports().get(1);
        assertNull(second.comment());
        assertEquals(List.of(19), second.categories());
        assertEquals("CN", second.reporterCountryCode());
    }

    @Test
    void nonVerboseCheckOmitsVerboseQueryParameter() {
        AbuseIpDbClient.CheckCallResult result = client.check("203.0.113.5", 1, "key", 3000, false);

        assertTrue(result.success());
        assertEquals("ipAddress=203.0.113.5&maxAgeInDays=1", lastQuery.get());
    }
}
