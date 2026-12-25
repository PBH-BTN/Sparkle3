package com.ghostchu.btn.sparkle.service.btn;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BtnConfigCatalogTest {
    @Test
    void exposesEveryYamlPingSetting() {
        Set<String> keys = BtnConfigCatalog.keys().stream()
                .filter(key -> key.startsWith("sparkle.ping."))
                .collect(java.util.stream.Collectors.toSet());

        assertEquals(74, keys.size());
        assertEquals("86400000", BtnConfigCatalog.definition("sparkle.ping.heartbeat.volume-risk-lookback-ms").defaultValue());
        assertEquals("false", BtnConfigCatalog.definition("sparkle.ping.heartbeat.volume-risk-auto-ban-enabled").defaultValue());
        assertEquals("259200000", BtnConfigCatalog.definition("sparkle.ping.heartbeat.volume-risk-ban-duration-ms").defaultValue());
        assertEquals("259200000", BtnConfigCatalog.definition("sparkle.ping.sync-banhistory.replay-suspension.ban-duration-ms").defaultValue());
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.data-retention-cron"));
        assertTrue(keys.contains("sparkle.ping.reconfigure.random-initial-delay"));
        assertTrue(keys.contains("sparkle.ping.rule-ip-allowlist.pow-captcha"));
        assertTrue(keys.contains("sparkle.ping.rule-ip-permissivelist.enabled"));
        assertTrue(keys.contains("sparkle.ping.rule-ip-permissivelist.endpoint"));
        assertTrue(keys.contains("sparkle.ping.query-ip.iframe-endpoint"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.repeat-ban-suppression"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.repeat-ban-windows"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.repeat-ban-window-ms"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.repeat-ban-quiet-ms"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.replay-window-days"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.replay-suspension.batch-detection-enabled"));
        assertTrue(keys.contains("sparkle.ping.sync-banhistory.replay-suspension.log-detection-enabled"));
    }

    @Test
    void catalogMatchesApplicationYaml() throws Exception {
        Set<String> yamlKeys = new HashSet<>();
        for (PropertySource<?> source : new YamlPropertySourceLoader().load(
                "application.yaml",
                new ClassPathResource("application.yaml")
        )) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String name : enumerable.getPropertyNames()) {
                if (name.startsWith("sparkle.ping.")) {
                    yamlKeys.add(name);
                }
                if (name.startsWith("sparkle.ping.sync-banhistory.replay-suspension.")
                        || name.startsWith("sparkle.ping.heartbeat.volume-risk-")) {
                    assertEquals(BtnConfigCatalog.definition(name).defaultValue(), String.valueOf(source.getProperty(name)));
                }
            }
        }

        Set<String> catalogPingKeys = BtnConfigCatalog.keys().stream()
                .filter(key -> key.startsWith("sparkle.ping."))
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(yamlKeys, catalogPingKeys);
    }

    @Test
    void includesOtherBusinessSettingsMigratedFromYaml() {
        Set<String> keys = new HashSet<>(BtnConfigCatalog.keys());

        assertTrue(keys.contains("sparkle.root-url"));
        assertTrue(keys.contains("sparkle.chn-root-url"));
        assertTrue(keys.contains("sparkle.captcha.pow.difficulty-bits"));
        assertTrue(keys.contains("sparkle.query.query-ip.bans-counting-duration"));
        assertTrue(keys.contains("sparkle.ranking.weight.user-swarm-statistics.sent-traffic-other-ack"));
        assertEquals("24", BtnConfigCatalog.definition("sparkle.ranking.ban.ipv4-prefix").defaultValue());
        assertEquals("56", BtnConfigCatalog.definition("sparkle.ranking.ban.ipv6-prefix").defaultValue());
        assertTrue(keys.contains("sparkle.admin.user-ip-warning.cron"));
        assertEquals(Set.of("sparkle.measure.globalping-token"), keys.stream()
                .filter(key -> key.startsWith("sparkle.measure."))
                .collect(java.util.stream.Collectors.toSet()));
        assertTrue(BtnConfigCatalog.definition("sparkle.measure.globalping-token").sensitive());
        assertTrue(keys.contains("sparkle.points.time-zone"));
        assertTrue(keys.contains("sparkle.version-alert.from-address"));
        assertTrue(keys.contains("sparkle.userapp.auto-account.holder-uid"));
        assertTrue(keys.contains("sparkle.retention.cleanup-batch-size"));
        assertTrue(keys.contains("sparkle.retention.cleanup-max-duration-ms"));
        assertTrue(keys.contains("sparkle.retention.cleanup-batch-delay-ms"));
        assertTrue(keys.contains("sparkle.retention.cleanup-include-compressed-chunks"));
    }

    @Test
    void matchesTheProductionYamlDefaults() {
        assertEquals(
                "900000",
                BtnConfigCatalog.definition("sparkle.ping.sync-banhistory.interval").defaultValue()
        );
        assertEquals(
                "15000",
                BtnConfigCatalog.definition("sparkle.ping.sync-banhistory.random-initial-delay").defaultValue()
        );
        assertEquals(
                "false",
                BtnConfigCatalog.definition("sparkle.ping.query-ip.pow-captcha").defaultValue()
        );
        assertEquals(
                "20",
                BtnConfigCatalog.definition(
                        "sparkle.ranking.weight.user-swarm-statistics.sent-traffic-other-ack"
                ).defaultValue()
        );
        assertEquals(
                "1",
                BtnConfigCatalog.definition(
                        "sparkle.ranking.weight.user-swarm-statistics.received-traffic-self-report"
                ).defaultValue()
        );
    }

    @Test
    void everyBusinessSettingHasABtnFieldOrDedicatedUi() throws Exception {
        List<String> dedicatedPrefixes = List.of(
                "sparkle.analyse.",
                "sparkle.client-discovery.",
                "sparkle.homepage-statistics-refresh.",
                "sparkle.homepage.",
                "sparkle.swarm-statistics-track.",
                "sparkle.footer.",
                "sparkle.user-contact-email.",
                "sparkle.github-sync.",
                "sparkle.github-community.",
                "sparkle.afdian.",
                "sparkle.memberships.",
                "sparkle.flarum-integration."
        );
        for (PropertySource<?> source : new YamlPropertySourceLoader().load(
                "application.yaml",
                new ClassPathResource("application.yaml")
        )) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String key : enumerable.getPropertyNames()) {
                if (!key.startsWith("sparkle.")) {
                    continue;
                }
                assertTrue(
                        BtnConfigCatalog.definition(key) != null
                                || dedicatedPrefixes.stream().anyMatch(key::startsWith),
                        "Business config has no management UI: " + key
                );
            }
        }
    }
}
