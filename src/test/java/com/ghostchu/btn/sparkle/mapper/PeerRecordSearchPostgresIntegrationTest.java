package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryQueryDto;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryQueryDto;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.converter.InetAddressTypeHandler;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.entity.ClientDiscovery;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.service.impl.BanHistoryServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.ClientDiscoveryServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.SwarmTrackerServiceImpl;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Function;

import static com.ghostchu.btn.sparkle.autoconfig.JacksonConfig.objectMapper;
import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*(\\?.*)?")
class PeerRecordSearchPostgresIntegrationTest {
    @Test
    void bansCombineIndependentTextModesWithNetworkAndTimeBounds() throws Exception {
        try (var session = openSession(BanHistoryMapper.class);
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE ban_history (
                        id bigint, populate_time timestamptz, torrent_id bigint, peer_ip inet, peer_port integer,
                        peer_id varchar(20), peer_client_name text, module_name text, rule text, description text
                    );
                    INSERT INTO ban_history VALUES
                        (1, '2026-02-07 00:00Z', 7, '192.0.2.1', 6881, '-qB1-', 'qBittorrent', 'M', 'Peer Block', 'Bad Client'),
                        (2, '2026-02-06 00:00Z', 7, '198.51.100.1', 6881, '-qB2-', 'qBittorrent', 'M', 'Peer Block', 'Bad Client'),
                        (3, '2026-02-05 00:00Z', 7, '192.0.2.2', 6881, '-QB3-', 'qBittorrent', 'M', 'Peer Block', 'Bad Client'),
                        (4, '2026-01-31 23:59Z', 7, '192.0.2.3', 6881, '-qB4-', 'qBittorrent', 'M', 'Peer Block', 'Bad Client');
                    """);
            var mapper = session.getMapper(BanHistoryMapper.class);
            var now = OffsetDateTime.parse("2026-02-08T00:00Z");
            var filters = objectMapper.readValue("""
                    {"peerId":"qB","peerIdMatchMode":"CONTAINS","peerClientName":"QBIT","peerClientNameMatchMode":"PREFIX",
                     "rule":"block","ruleMatchMode":"CONTAINS","description":"bad","descriptionMatchMode":"PREFIX",
                     "peerIp":"192.0.2.0/24","peerPort":6881,"torrentId":7,"moduleName":"M"}
                    """, BanHistoryQueryDto.class);
            assertPage(mapper, BanHistoryServiceImpl.buildQuery(filters, now), BanHistory::getId, 1L);
            filters.setModuleName("Other");
            assertPage(mapper, BanHistoryServiceImpl.buildQuery(filters, now), BanHistory::getId);

            var legacy = objectMapper.readValue("{\"peerId\":\"qB\"}", BanHistoryQueryDto.class);
            assertPage(mapper, BanHistoryServiceImpl.buildQuery(legacy, now), BanHistory::getId);
            legacy.setPeerId("-qB");
            assertPage(mapper, BanHistoryServiceImpl.buildQuery(legacy, now), BanHistory::getId, 1L, 2L);
        }
    }

    @Test
    void swarmFiltersUseDisplayedProgressAndInclusiveObservationBounds() throws Exception {
        try (var session = openSession(SwarmTrackerMapper.class);
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE torrent (id bigint, private_torrent boolean);
                    CREATE TEMP TABLE swarm_tracker (
                        id bigint, torrent_id bigint, peer_ip inet, peer_port integer, peer_id varchar(20),
                        peer_client_name text, peer_progress double precision, user_progress double precision,
                        from_peer_traffic bigint, to_peer_traffic bigint, flags text,
                        first_time_seen timestamptz, last_time_seen timestamptz
                    );
                    INSERT INTO swarm_tracker VALUES
                        (1, 7, '2001:db8::1', 80, '-UT1-', 'uTorrent', 0.123456, 0.499999,
                         1024, 2048, 'DI', '2026-02-01 00:00Z', '2026-02-02 00:00Z'),
                        (2, 7, '2001:db8::2', 80, '-UT2-', 'uTorrent', 0.123444, 0.499999,
                         1024, 2048, 'DI', '2026-02-01 00:00Z', '2026-02-02 00:00Z'),
                        (3, 8, '2001:db8::3', 80, '-UT3-', 'uTorrent', 0.123456, 0.499999,
                         1024, 2048, 'DI', '2026-02-01 00:00Z', '2026-02-02 00:00Z'),
                        (4, 7, '2001:db8::4', 80, '-UT4-', 'uTorrent', 0.123556, 0.499999,
                         1024, 2048, 'DI', '2026-02-01 00:00Z', '2026-02-02 00:00Z');
                    """);
            var mapper = session.getMapper(SwarmTrackerMapper.class);
            var filters = objectMapper.readValue("""
                    {"torrentId":7,"peerIp":"2001:db8::/32","peerPort":80,"peerId":"-UT","peerIdMatchMode":"PREFIX",
                     "peerClientName":"TORR","peerClientNameMatchMode":"CONTAINS","flags":"I",
                     "peerProgressMin":0.1235,"peerProgressMax":0.1235,"userProgressMin":0.5,"userProgressMax":0.5,
                     "fromPeerTraffic":1024,"toPeerTraffic":2048,
                     "firstTimeSeenAfter":"2026-02-01T08:00:00+08:00","firstTimeSeenBefore":"2026-02-01T00:00:00Z",
                     "lastTimeSeenAfter":"2026-02-02T00:00:00Z","lastTimeSeenBefore":"2026-02-02T00:00:00Z"}
                    """, SwarmTrackerQueryDto.class);
            assertPage(mapper, SwarmTrackerServiceImpl.buildQuery(filters, null), SwarmTracker::getId, 1L);
            filters.setFromPeerTraffic(1025L);
            assertPage(mapper, SwarmTrackerServiceImpl.buildQuery(filters, null), SwarmTracker::getId);
            var earlier = objectMapper.readValue("""
                    {"lastTimeSeenBefore":"2026-02-01T23:59:59Z"}
                    """, SwarmTrackerQueryDto.class);
            assertPage(mapper, SwarmTrackerServiceImpl.buildQuery(earlier, null), SwarmTracker::getId);

            var legacy = objectMapper.readValue("{\"peerId\":\"UT\"}", SwarmTrackerQueryDto.class);
            assertPage(mapper, SwarmTrackerServiceImpl.buildQuery(legacy, 8L), SwarmTracker::getId, 3L);
            legacy.setPeerClientName("torrent");
            assertPage(mapper, SwarmTrackerServiceImpl.buildQuery(legacy, 8L), SwarmTracker::getId);
        }
    }

    @Test
    void swarmPeerIdPrefixDeferredPaginationPreservesFilteringSortingAndGeoIp() throws Exception {
        try (var session = openSessionWithXml(SwarmTrackerMapper.class, "mapper/SwarmTrackerMapper.xml");
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE torrent (id bigint, private_torrent boolean);
                    CREATE TEMP TABLE swarm_tracker (
                        id bigint PRIMARY KEY, userapps_id bigint, user_downloader varchar(255) NOT NULL,
                        torrent_id bigint NOT NULL, peer_ip inet NOT NULL, peer_port integer NOT NULL,
                        peer_id varchar(20), peer_client_name text, peer_progress double precision NOT NULL,
                        from_peer_traffic bigint NOT NULL, to_peer_traffic bigint NOT NULL,
                        from_peer_traffic_offset bigint NOT NULL, to_peer_traffic_offset bigint NOT NULL,
                        flags varchar(255), first_time_seen timestamptz NOT NULL, last_time_seen timestamptz NOT NULL,
                        user_progress double precision NOT NULL, peer_geoip jsonb, extensions jsonb
                    );
                    CREATE INDEX swarm_tracker_peer_id_prefix_last_seen_tmp_idx
                        ON swarm_tracker (peer_id varchar_pattern_ops, last_time_seen DESC, id DESC);
                    INSERT INTO swarm_tracker (
                        id, userapps_id, user_downloader, torrent_id, peer_ip, peer_port, peer_id,
                        peer_client_name, peer_progress, from_peer_traffic, to_peer_traffic,
                        from_peer_traffic_offset, to_peer_traffic_offset, flags, first_time_seen,
                        last_time_seen, user_progress, peer_geoip
                    ) VALUES
                        (1, 10, 'qB', 7, '192.0.2.1', 6881, '-XL0020-aaaaaaaaaaaa', 'Xunlei', 0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-03 00:00Z', 1.0, '{"country":{"iso":"CN"}}'),
                        (2, 10, 'qB', 7, '192.0.2.2', 6882, '-XL0020-bbbbbbbbbbbb', 'Xunlei', 0.5, 300, 400, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-05 00:00Z', 1.0, '{"country":{"iso":"US"}}'),
                        (3, 10, 'qB', 7, '192.0.2.3', 6883, '-XL0020.cccccccccccc', 'Other',  0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-06 00:00Z', 1.0, NULL),
                        (4, 10, 'qB', 7, '192.0.2.4', 6884, '-XL0012-dddddddddddd', 'Xunlei', 0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-07 00:00Z', 1.0, NULL),
                        (5, 10, 'qB', 7, '192.0.2.5', 6885, 'A%B_\\!123',          'Wild',   0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-04 00:00Z', 1.0, NULL),
                        (6, 10, 'qB', 7, '192.0.2.6', 6886, 'AqBx\\!123',          'Wild',   0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-04 00:00Z', 1.0, NULL),
                        (7, 10, 'qB', 7, '192.0.2.7', 6887, NULL,                  'None',   0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-04 00:00Z', 1.0, NULL),
                        (8, 10, 'qB', 7, '192.0.2.8', 6888, '',                    'Empty',  0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-04 00:00Z', 1.0, NULL),
                        (9, 10, 'qB', 7, '192.0.2.9', 6889, 'N/A-1',               'Literal',0.5, 100, 200, 0, 0, 'D', '2026-02-01 00:00Z', '2026-02-04 00:00Z', 1.0, NULL);
                    """);
            var service = new SwarmTrackerServiceImpl();
            org.springframework.test.util.ReflectionTestUtils.setField(
                    service, "baseMapper", session.getMapper(SwarmTrackerMapper.class)
            );

            var xlQuery = objectMapper.readValue("""
                    {"peerId":"-XL0020-","peerIdMatchMode":"PREFIX","sortBy":"last_time_seen","sortOrder":"desc"}
                    """, SwarmTrackerQueryDto.class);
            var page1 = service.querySwarmTracker(xlQuery, null, new Page<>(1, 1));
            assertEquals(2L, page1.getTotal());
            assertEquals(List.of(2L), page1.getRecords().stream().map(SwarmTracker::getId).toList());
            assertEquals("US", page1.getRecords().getFirst().getPeerGeoip().getCountry());
            assertEquals("192.0.2.2", page1.getRecords().getFirst().getPeerIp().getHostAddress());

            var page2 = service.querySwarmTracker(xlQuery, null, new Page<>(2, 1));
            assertEquals(2L, page2.getTotal());
            assertEquals(List.of(1L), page2.getRecords().stream().map(SwarmTracker::getId).toList());
            assertEquals("CN", page2.getRecords().getFirst().getPeerGeoip().getCountry());

            var literalWildcards = objectMapper.readValue("""
                    {"peerId":"A%B_\\\\!","peerIdMatchMode":"PREFIX"}
                    """, SwarmTrackerQueryDto.class);
            var wildPage = service.querySwarmTracker(literalWildcards, null, new Page<>(1, 10));
            assertEquals(1L, wildPage.getTotal());
            assertEquals(List.of(5L), wildPage.getRecords().stream().map(SwarmTracker::getId).toList());

            var missing = objectMapper.readValue("""
                    {"peerId":"N/A","peerIdMatchMode":"PREFIX"}
                    """, SwarmTrackerQueryDto.class);
            var missingPage = service.querySwarmTracker(missing, null, new Page<>(1, 10));
            assertEquals(3L, missingPage.getTotal());
            statement.execute("INSERT INTO torrent VALUES (7, true)");
            session.clearCache();
            var hidden = service.querySwarmTracker(xlQuery, null, new Page<>(1, 1));
            assertEquals(0L, hidden.getTotal());
            assertEquals(List.of(), hidden.getRecords());
            assertEquals(List.of(9L, 8L, 7L), missingPage.getRecords().stream().map(SwarmTracker::getId).toList());
        }
    }

    @Test
    void geoIpFieldsMatchNestedJsonInBothBansAndSwarm() throws Exception {
        try (var session = openSession(BanHistoryMapper.class, SwarmTrackerMapper.class);
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE ban_history (
                        id bigint, populate_time timestamptz, peer_id varchar(20), peer_geoip jsonb
                    );
                    INSERT INTO ban_history VALUES
                        (1, '2026-02-07 00:00Z', '-qB1-', '{
                            "country":{"iso":"CN","name":"China"},
                            "city":{"iso":410522,"name":"河南省 安阳市 安阳县","cnProvince":"河南省",
                                    "cnCity":"安阳市","cnDistricts":"安阳县"},
                            "as":{"number":1234,"organization":"Example AS","ipAddress":"2001:db8:0:0:0:0:0:1",
                                  "network":{"ipAddress":"2001:db8:0:0:0:0:0:0","prefixLength":32}},
                            "network":{"isp":"Example Telecom","netType":"Broadband"}
                        }'),
                        (2, '2026-02-06 00:00Z', '-qB2-', '{"country":"CN","city":410522,"as":1234,"network":{"isp":"Example Telecom","netType":"Broadband"}}'),
                        (3, '2026-02-05 00:00Z', '-qB3-', '{"as":null,"network":{"isp":""}}'),
                        (4, '2026-02-04 00:00Z', '-qB4-', NULL),
                        (5, '2026-02-03 00:00Z', '-UT5-', '{}');
                    CREATE TEMP TABLE torrent (id bigint, private_torrent boolean);
                    CREATE TEMP TABLE swarm_tracker AS
                        SELECT id, 7 AS torrent_id, populate_time AS last_time_seen, peer_id, peer_geoip FROM ban_history;
                    """);
            var bans = session.getMapper(BanHistoryMapper.class);
            var swarm = session.getMapper(SwarmTrackerMapper.class);
            var now = OffsetDateTime.parse("2026-02-08T00:00Z");
            var allFields = """
                    {"geoIp":{"countryIso":"cn","cityIso":"4105","asNumber":"1234","isp":"tele","netType":"BAND"}}
                    """;
            var banFilter = objectMapper.readValue(allFields, BanHistoryQueryDto.class);
            var swarmFilter = objectMapper.readValue(allFields, SwarmTrackerQueryDto.class);
            assertPage(bans, BanHistoryServiceImpl.buildQuery(banFilter, now), BanHistory::getId, 1L, 2L);
            assertPage(swarm, SwarmTrackerServiceImpl.buildQuery(swarmFilter, null), SwarmTracker::getId, 1L, 2L);

            var exactNumber = objectMapper.readValue("""
                    {"geoIp":{"countryIso":"cn","cityIso":"410522","asNumber":"1234"}}
                    """, BanHistoryQueryDto.class);
            assertPage(bans, BanHistoryServiceImpl.buildQuery(exactNumber, now), BanHistory::getId, 1L, 2L);
            var wrongAsn = objectMapper.readValue("""
                    {"geoIp":{"countryIso":"cn","asNumber":"9999"}}
                    """, SwarmTrackerQueryDto.class);
            assertPage(swarm, SwarmTrackerServiceImpl.buildQuery(wrongAsn, null), SwarmTracker::getId);

            var missing = """
                    {"peerId":"-qB","geoIp":{"asNumber":"N/A","isp":"N/A"}}
                    """;
            var banMissing = objectMapper.readValue(missing, BanHistoryQueryDto.class);
            var swarmMissing = objectMapper.readValue(missing, SwarmTrackerQueryDto.class);
            assertPage(bans, BanHistoryServiceImpl.buildQuery(banMissing, now), BanHistory::getId, 3L, 4L);
            assertPage(swarm, SwarmTrackerServiceImpl.buildQuery(swarmMissing, null), SwarmTracker::getId, 3L, 4L);
        }
    }

    @Test
    void discoveryTreatsWildcardsLiterallyAndKeepsMissingValuesInsideOtherFilters() throws Exception {
        try (var session = openSession(ClientDiscoveryMapper.class);
             var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE client_discovery (
                        hash bigint, peer_id varchar(20), peer_client_name text, client_type text,
                        client_semver text, found_at timestamptz
                    );
                    INSERT INTO client_discovery VALUES
                        (1, 'A%B_', E'App%_\\\\Release', 'A', '1.2.3', '2026-02-06 00:00Z'),
                        (2, 'AqBx', 'AppXRelease', 'A', '1.2.3', '2026-02-05 00:00Z'),
                        (3, NULL, '', 'A', NULL, '2026-02-04 00:00Z'),
                        (4, '', NULL, 'A', NULL, '2026-02-03 00:00Z'),
                        (5, 'N/A', 'N/A client', 'A', NULL, '2026-02-02 00:00Z'),
                        (6, NULL, NULL, 'B', NULL, '2026-02-01 00:00Z');
                    """);
            var mapper = session.getMapper(ClientDiscoveryMapper.class);
            var literal = objectMapper.readValue("""
                    {"peerClientName":"%_\\\\re","peerClientNameMatchMode":"CONTAINS","clientSemver":"2.3"}
                    """, ClientDiscoveryQueryDto.class);
            assertPage(mapper, ClientDiscoveryServiceImpl.buildQuery(literal), ClientDiscovery::getHash, 1L);
            var prefix = objectMapper.readValue("""
                    {"peerId":"A%B_","peerIdMatchMode":"PREFIX"}
                    """, ClientDiscoveryQueryDto.class);
            assertPage(mapper, ClientDiscoveryServiceImpl.buildQuery(prefix), ClientDiscovery::getHash, 1L);
            var missing = objectMapper.readValue("""
                    {"peerId":"N/A","peerClientName":"N/A","clientType":"A"}
                    """, ClientDiscoveryQueryDto.class);
            assertPage(mapper, ClientDiscoveryServiceImpl.buildQuery(missing), ClientDiscovery::getHash, 3L, 4L, 5L);
            missing.setClientSemver("2.3");
            assertPage(mapper, ClientDiscoveryServiceImpl.buildQuery(missing), ClientDiscovery::getHash);
        }
    }

    private static SqlSession openSession(Class<?>... mappers) {
        var dataSource = new UnpooledDataSource("org.postgresql.Driver", System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"));
        var config = new MybatisConfiguration(new Environment("peer-search", new JdbcTransactionFactory(), dataSource));
        config.getTypeHandlerRegistry().register(InetAddressTypeHandler.class);
        var pagination = new MybatisPlusInterceptor();
        pagination.addInnerInterceptor(new PaginationInnerInterceptor(DbType.POSTGRE_SQL));
        config.addInterceptor(pagination);
        for (var mapper : mappers) {
            config.addMapper(mapper);
        }
        return new MybatisSqlSessionFactoryBuilder().build(config).openSession(false);
    }

    private static SqlSession openSessionWithXml(Class<?> mapper, String xmlResource) throws Exception {
        var dataSource = new UnpooledDataSource("org.postgresql.Driver", System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"));
        var config = new MybatisConfiguration(new Environment("peer-search-xml", new JdbcTransactionFactory(), dataSource));
        config.getTypeHandlerRegistry().register(InetAddressTypeHandler.class);
        config.addMapper(mapper);
        try (var input = PeerRecordSearchPostgresIntegrationTest.class.getClassLoader().getResourceAsStream(xmlResource)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, xmlResource, config.getSqlFragments()).parse();
        }
        return new MybatisSqlSessionFactoryBuilder().build(config).openSession(false);
    }

    private static <T> void assertPage(BaseMapper<T> mapper, QueryWrapper<T> query,
                                       Function<T, Long> id, Long... expectedIds) {
        var page = new Page<T>(1, 10);
        query.select(mapper instanceof ClientDiscoveryMapper ? "hash" : "id");
        String segment = query.getSqlSegment();
        page.setOptimizeCountSql(!segment.contains("<<=") && !segment.contains("~>=~"));
        mapper.selectPage(page, query);
        assertEquals(expectedIds.length, page.getTotal());
        assertEquals(List.of(expectedIds), page.getRecords().stream().map(id).toList());
    }
}
