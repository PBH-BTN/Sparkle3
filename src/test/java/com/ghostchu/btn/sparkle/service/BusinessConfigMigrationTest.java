package com.ghostchu.btn.sparkle.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusinessConfigMigrationTest {
    private static final Pattern SQL_DEFAULT_KEY = Pattern.compile(
            "(?m)^\\s*\\(\\s*(?:\\R\\s*)?'(sparkle\\.[^']+)',"
    );

    @Test
    void seedsEveryBusinessSettingFromApplicationYaml() throws Exception {
        Set<String> yamlKeys = new HashSet<>();
        for (PropertySource<?> source : new YamlPropertySourceLoader().load(
                "application.yaml",
                new ClassPathResource("application.yaml")
        )) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String key : enumerable.getPropertyNames()) {
                if (DatabaseConfigService.isManagedKey(key)) {
                    yamlKeys.add(key);
                }
            }
        }

        String sql = new ClassPathResource(
                "db/migration/V44__business_config_defaults.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V47__community_groups.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V48__afdian_integration.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V49__pbh_license_v2.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V51__membership_currency_rates.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V52__flarum_integration_config.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V72__homepage_network_traffic_config.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V73__homepage_traffic_audiences.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V75__ban_submission_guard_config.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V78__btn_ip_query_config_defaults.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V87__btn_report_volume_alerts.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V88__ban_replay_application_suspensions.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V98__geoip_permissive.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V99__data_retention_rules.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V101__retention_compressed_chunk_setting.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V103__heartbeat_ip_risk.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V104__ban_replay_suspension_duration.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V113__ban_submission_guard_window_config.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V115__ban_ranking_prefix_config.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V130__optimize_analyse_rule_indexes.sql"
        ).getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource(
                "db/migration/V131__homepage_statistics_refresh_schedule_defaults.sql"
        ).getContentAsString(StandardCharsets.UTF_8);
        Matcher matcher = SQL_DEFAULT_KEY.matcher(sql);
        Set<String> sqlKeys = new HashSet<>();
        while (matcher.find()) {
            assertTrue(sqlKeys.add(matcher.group(1)), "Duplicate SQL default: " + matcher.group(1));
        }
        sqlKeys.removeIf(DatabaseConfigService::isRemovedPointConfigKey);
        sqlKeys.removeIf(DatabaseConfigService::isRemovedHeartbeatQueueKey);
        sqlKeys.removeIf(DatabaseConfigService::isRemovedUnimplementedConfigKey);
        sqlKeys.removeIf(DatabaseConfigService::isRemovedHomepageStatisticsRefreshKey);

        assertEquals(yamlKeys, sqlKeys);
    }

    @Test
    void usesPlaceholdersForCredentialsAndIdentity() throws Exception {
        String sql = new ClassPathResource(
                "db/migration/V44__business_config_defaults.sql"
        ).getContentAsString(StandardCharsets.UTF_8);

        assertTrue(sql.contains(
                "('sparkle.github-sync.personal-access-token', 'foobar'"
        ));
        assertTrue(sql.contains("('sparkle.measure.globalping-token', 'foobar'"));
        assertTrue(sql.contains(
                "('sparkle.github-sync.org-name', 'example'"
        ));
        assertTrue(sql.contains(
                "('sparkle.user-contact-email.from-address', 'example@example.com'"
        ));
        assertFalse(sql.contains("github_pat_"));
        assertFalse(sql.contains("glsa_"));
        assertFalse(sql.contains("${"), "Flyway SQL must not contain Spring-style placeholders");
    }

    @Test
    void onlyExplicitProductionYamlKeysReplaceExistingValues() throws Exception {
        String sql = new ClassPathResource(
                "db/migration/V44__business_config_defaults.sql"
        ).getContentAsString(StandardCharsets.UTF_8);

        assertTrue(sql.contains(
                "('sparkle.ping.sync-banhistory.interval', '900000', "
                        + "'number', 'sparkle.ping', false, true, true)"
        ));
        assertTrue(sql.contains(
                "('sparkle.analyse.concurrent-download-analyse.threshold-concurrent', "
                        + "'80', 'number', 'sparkle.analyse', false, true, true)"
        ));
        assertTrue(sql.contains(
                "('sparkle.analyse.mass-download-monitor.threshold-download', "
                        + "'10737418240', 'number', 'sparkle.analyse', false, true, false)"
        ));
        assertTrue(sql.contains("WHERE EXCLUDED.source = 'sql-default-overwrite'"));
        assertFalse(sql.contains("WHERE defaults.overwrite_existing"));
    }
}
