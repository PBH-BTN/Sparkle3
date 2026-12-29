package com.ghostchu.btn.sparkle.service.abuseipdb;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Official AbuseIPDB v2 report category catalog (IDs 1–23).
 */
public final class AbuseIpDbCategoryCatalog {
    public record Category(
            @Schema(description = "Official AbuseIPDB category ID.") int id,
            @Schema(description = "Official AbuseIPDB English category title.") String name,
            @Schema(description = "Whether this category is commonly relevant for malicious BitTorrent peers.") boolean recommendedForBtn
    ) {
    }

    private static final List<Category> CATEGORIES = List.of(
            new Category(1, "DNS Compromise", false),
            new Category(2, "DNS Poisoning", false),
            new Category(3, "Fraud Orders", false),
            new Category(4, "DDoS Attack", true),
            new Category(5, "FTP Brute-Force", false),
            new Category(6, "Ping of Death", false),
            new Category(7, "Phishing", false),
            new Category(8, "Fraud VoIP", false),
            new Category(9, "Open Proxy", true),
            new Category(10, "Web Spam", false),
            new Category(11, "Email Spam", false),
            new Category(12, "Blog Spam", false),
            new Category(13, "VPN IP", false),
            new Category(14, "Port Scan", true),
            new Category(15, "Hacking", true),
            new Category(16, "SQL Injection", false),
            new Category(17, "Spoofing", true),
            new Category(18, "Brute-Force", false),
            new Category(19, "Bad Web Bot", true),
            new Category(20, "Exploited Host", true),
            new Category(21, "Web App Attack", false),
            new Category(22, "SSH", false),
            new Category(23, "IoT Targeted", false)
    );

    private static final Map<Integer, Category> BY_ID = CATEGORIES.stream()
            .collect(Collectors.toUnmodifiableMap(Category::id, Function.identity()));

    private static final Set<Integer> VALID_IDS = BY_ID.keySet();

    private AbuseIpDbCategoryCatalog() {
    }

    public static List<Category> all() {
        return CATEGORIES;
    }

    public static boolean isValid(int id) {
        return VALID_IDS.contains(id);
    }

    public static Category get(int id) {
        return BY_ID.get(id);
    }

    public static List<Integer> normalize(List<Integer> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        return raw.stream()
                .filter(id -> id != null && VALID_IDS.contains(id))
                .distinct()
                .sorted()
                .toList();
    }
}
