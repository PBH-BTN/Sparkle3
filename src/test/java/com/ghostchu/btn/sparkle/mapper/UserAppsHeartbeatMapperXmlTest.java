package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.converter.InetAddressTypeHandler;
import com.ghostchu.btn.sparkle.converter.JsonbTypeHandler;
import com.ghostchu.btn.sparkle.entity.UserappsHeartbeat;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.InputStream;
import java.sql.DriverManager;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class UserAppsHeartbeatMapperXmlTest {

    @Test
    void upsertResolvesGeoipTypeHandler() throws Exception {
        var statement = configuration().getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper.upsert"
        );
        var geoipMapping = statement.getBoundSql(new UserappsHeartbeat()).getParameterMappings().stream()
                .filter(mapping -> "geoip".equals(mapping.getProperty()))
                .findFirst()
                .orElseThrow();

        assertInstanceOf(JsonbTypeHandler.class, geoipMapping.getTypeHandler());
    }

    @Test
    void activeHeartbeatsBatchResolvesIpAndGeoipResultHandlers() throws Exception {
        var statement = configuration().getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper.selectActiveHeartbeatsBatch"
        );
        var mappings = statement.getResultMaps().getFirst().getResultMappings();
        var ipMapping = mappings.stream()
                .filter(mapping -> "ip".equals(mapping.getProperty()))
                .findFirst()
                .orElseThrow();
        var geoipMapping = mappings.stream()
                .filter(mapping -> "geoip".equals(mapping.getProperty()))
                .findFirst()
                .orElseThrow();

        assertInstanceOf(InetAddressTypeHandler.class, ipMapping.getTypeHandler());
        assertInstanceOf(JsonbTypeHandler.class, geoipMapping.getTypeHandler());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*(\\?.*)?")
    void findsLatestHeartbeatWithAnExistingOwnerAndMapsModerationStatus() throws Exception {
        try (var connection = DriverManager.getConnection(System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"))) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TEMP TABLE userapps_heartbeat (userapp_id bigint, ip inet, last_seen_at timestamptz);
                        CREATE TEMP TABLE userapp (id bigint, owner bigint);
                        CREATE TEMP TABLE "user" (id bigint, nickname text, nickname_moderation_status text);
                        INSERT INTO "user" VALUES (1, 'older', 'APPROVED'), (2, 'newer', 'PENDING');
                        INSERT INTO userapp VALUES (10, 1), (20, 2), (30, 3);
                        INSERT INTO userapps_heartbeat VALUES
                            (20, '192.0.3.1', '2026-02-01 13:00Z'),
                            (30, '192.0.2.1', '2026-02-01 12:00Z'),
                            (20, '192.0.2.1', '2026-02-01 11:00Z'),
                            (10, '192.0.2.1', '2026-02-01 10:00Z'),
                            (10, '2001:db8::1', '2026-02-01 00:00Z');
                        """);
            }
            try (var session = new SqlSessionFactoryBuilder().build(configuration()).openSession(connection)) {
                var mapper = session.getMapper(UserAppsHeartbeatMapper.class);
                var cutoff = OffsetDateTime.parse("2026-02-01T00:00Z");
                var user = mapper.selectLatestUserInScope("192.0.2.0/24", cutoff);
                assertEquals(2L, user.getId());
                assertEquals("newer", user.getNickname());
                assertFalse(user.isNicknamePubliclyVisible());
                assertNull(mapper.selectLatestUserInScope("2001:db8::/32", cutoff));
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*(\\?.*)?")
    void pagesMatchingApplicationsWithCurrentOwnersAndAggregatesOnlyMatchingIps() throws Exception {
        try (var connection = DriverManager.getConnection(System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"))) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TEMP TABLE userapps_heartbeat (userapp_id bigint, ip inet, last_seen_at timestamptz);
                        CREATE TEMP TABLE userapp (id bigint, app_id text, comment text, owner bigint);
                        CREATE TEMP TABLE "user" (id bigint, nickname text);
                        INSERT INTO "user" VALUES (9007199254740993, 'First owner'), (2, 'Second owner');
                        INSERT INTO userapp VALUES (10, 'app-a', 'App A', 9007199254740993),
                            (20, 'app-b', 'App B', 2), (30, 'orphan-app', '', 3), (40, 'app-c', '', 2);
                        INSERT INTO userapps_heartbeat VALUES
                            (10, '192.0.2.0', '2026-02-01 10:00Z'),
                            (10, '192.0.2.255', '2026-02-01 11:00Z'),
                            (10, '192.0.3.0', '2026-02-01 19:00Z'),
                            (10, '2001:db8::ffff', '2026-02-01 20:00Z'),
                            (20, '192.0.2.0', '2026-02-01 11:00Z'),
                            (30, '192.0.2.0', '2026-02-01 13:00Z'),
                            (40, '2001:db8:1::1', '2026-02-01 13:00Z'),
                            (50, '192.0.2.0', '2026-02-01 13:00Z');
                        """);
            }
            try (var session = new SqlSessionFactoryBuilder().build(configuration()).openSession(connection)) {
                var mapper = session.getMapper(UserAppsHeartbeatMapper.class);
                String subnet = "192.0.2.123/24";
                assertEquals(2, mapper.countMatchingApplications(subnet));
                var first = mapper.selectMatchingApplications(subnet, 0, 1).getFirst();
                assertEquals("app-a", first.appId());
                assertEquals("App A", first.appComment());
                assertEquals("9007199254740993", first.ownerId());
                assertEquals("First owner", first.ownerNickname());
                assertEquals(2, first.matchedIpCount());
                assertEquals(OffsetDateTime.parse("2026-02-01T11:00Z"), first.lastSeenAt());
                assertEquals("app-b", mapper.selectMatchingApplications(subnet, 1, 1).getFirst().appId());
                assertEquals(2, mapper.countMatchingApplications("192.0.2.0"));
                assertEquals(1, mapper.countMatchingApplications("2001:db8::/48"));
                assertEquals("app-a", mapper.selectMatchingApplications("2001:db8::ffff", 0, 20).getFirst().appId());
                assertEquals(0, mapper.countMatchingApplications("198.51.100.0/24"));
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*(\\?.*)?")
    void selectActiveHeartbeatsBatchFiltersSuspendedOrDeletedAndPagesNegativeIds() throws Exception {
        try (var connection = DriverManager.getConnection(System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"))) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TEMP TABLE userapps_heartbeat (
                            id bigint, userapp_id bigint, ip inet,
                            first_seen_at timestamptz, last_seen_at timestamptz, geoip jsonb
                        );
                        CREATE TEMP TABLE userapp (
                            id bigint, owner bigint, delete_at timestamptz,
                            banned_at timestamptz, unban_at timestamptz
                        );
                        CREATE TEMP TABLE "user" (
                            id bigint, banned_at timestamptz, unban_at timestamptz
                        );
                        INSERT INTO "user" VALUES
                            (1, NULL, NULL),
                            (2, '2026-01-01 00:00Z', NULL),
                            (3, '2025-01-01 00:00Z', '2025-02-01 00:00Z');
                        INSERT INTO userapp VALUES
                            (10, 1, NULL, NULL, NULL),
                            (11, 1, '2026-01-01 00:00Z', NULL, NULL),
                            (12, 1, NULL, '2026-01-01 00:00Z', NULL),
                            (13, 2, NULL, NULL, NULL),
                            (14, 3, NULL, NULL, NULL);
                        INSERT INTO userapps_heartbeat VALUES
                            (-500, 10, '192.0.2.10', '2026-02-01 10:00Z', '2026-02-01 11:30Z',
                                '{"country":{"iso":"CN"},"city":{"cnProvince":"广东省","cnCity":"广州市"}}'::jsonb),
                            (200, 14, '2001:db8::1', '2026-02-01 10:30Z', '2026-02-01 11:45Z',
                                '{"country":{"iso":"CN"},"city":{"cnProvince":"浙江省"}}'::jsonb),
                            (300, 11, '192.0.2.11', '2026-02-01 10:30Z', '2026-02-01 11:45Z', NULL),
                            (301, 12, '192.0.2.12', '2026-02-01 10:30Z', '2026-02-01 11:45Z', NULL),
                            (302, 13, '192.0.2.13', '2026-02-01 10:30Z', '2026-02-01 11:45Z', NULL),
                            (303, 10, '192.0.2.14', '2026-02-01 08:00Z', '2026-02-01 09:00Z', NULL);
                        """);
            }
            try (var session = new SqlSessionFactoryBuilder().build(configuration()).openSession(connection)) {
                var mapper = session.getMapper(UserAppsHeartbeatMapper.class);
                var start = OffsetDateTime.parse("2026-02-01T11:00:00Z");
                var end = OffsetDateTime.parse("2026-02-01T12:00:00Z");

                var firstBatch = mapper.selectActiveHeartbeatsBatch(start, end, null, 1);
                assertEquals(1, firstBatch.size());
                assertEquals(-500L, firstBatch.getFirst().getId());
                assertEquals("192.0.2.10", firstBatch.getFirst().getIp().getHostAddress());
                assertEquals("CN", firstBatch.getFirst().getGeoip().getCountry().getIso());
                assertEquals("广东省", firstBatch.getFirst().getGeoip().getCity().getCnProvince());
                assertEquals("广州市", firstBatch.getFirst().getGeoip().getCity().getCnCity());

                var secondBatch = mapper.selectActiveHeartbeatsBatch(start, end, firstBatch.getLast().getId(), 1);
                assertEquals(1, secondBatch.size());
                assertEquals(200L, secondBatch.getFirst().getId());
                assertEquals("2001:db8:0:0:0:0:0:1", secondBatch.getFirst().getIp().getHostAddress());

                var thirdBatch = mapper.selectActiveHeartbeatsBatch(start, end, secondBatch.getLast().getId(), 1);
                assertEquals(0, thirdBatch.size());
            }
        }
    }

    private Configuration configuration() throws Exception {
        String resource = "mapper/UserappsHeartbeatMapper.xml";
        Configuration configuration = new Configuration();
        configuration.getTypeHandlerRegistry().register(InetAddressTypeHandler.class);

        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }

        return configuration;
    }
}
