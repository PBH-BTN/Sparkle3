package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*(\\?.*)?")
class SwarmRankingPostgresIntegrationTest {
    @Test
    void individualRankingMatchesTheLeaderboardWithTiesWindowAndExcludedUsers() throws Exception {
        try (var connection = DriverManager.getConnection(System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"))) {
            connection.setAutoCommit(false);
            LocalDate throughDay = LocalDate.of(2026, 6, 10);
            LocalDate fromDay = throughDay.minusDays(6);
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TEMP TABLE user_traffic_daily (
                            user_id bigint NOT NULL,
                            day date NOT NULL,
                            upload numeric NOT NULL DEFAULT 0,
                            download numeric NOT NULL DEFAULT 0,
                            upload_ack numeric NOT NULL DEFAULT 0,
                            download_ack numeric NOT NULL DEFAULT 0,
                            PRIMARY KEY (user_id, day)
                        );
                        INSERT INTO user_traffic_daily (user_id, day, upload, download, upload_ack, download_ack) VALUES
                            (1, DATE '2026-06-03', 999, 999, 999, 999),
                            (1, DATE '2026-06-04', 2, 1, 1, 1),
                            (1, DATE '2026-06-10', 2, 0, 2, 1),
                            (2, DATE '2026-06-05', 0, 0, 8, 2),
                            (3, DATE '2026-06-06', 9, 6, 8, 7),
                            (4, DATE '2026-06-07', 1, 4, 2, 3);
                        """);
            }
            var configuration = new Configuration();
            String resource = "mapper/SwarmStatisticTrack.xml";
            try (var input = getClass().getClassLoader().getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
            try (var session = new SqlSessionFactoryBuilder().build(configuration).openSession(connection)) {
                var mapper = session.getMapper(UserSwarmStatisticMapper.class);
                List<Long> exclusions = List.of(3L);
                var leaderboard = mapper.calcUsersRanking(fromDay, throughDay, 1, 1, 2, 1, exclusions);
                for (var user : leaderboard) {
                    assertEquals(user, mapper.calcUserRanking(user.getUserId(), fromDay, throughDay, 1, 1, 2, 1, exclusions));
                }
                assertEquals(2L, mapper.calcUserRanking(1L, fromDay, throughDay, 1, 1, 2, 1, exclusions).getRank());
                assertEquals(2L, mapper.calcUserRanking(2L, fromDay, throughDay, 1, 1, 2, 1, exclusions).getRank());
                assertEquals(3L, mapper.calcUserRanking(1L, fromDay, throughDay, 1, 1, 2, 1, List.of()).getRank());
                assertNull(mapper.calcUserRanking(3L, fromDay, throughDay, 1, 1, 2, 1, exclusions));
                assertNull(mapper.calcUserRanking(99L, fromDay, throughDay, 1, 1, 2, 1, exclusions));

                var summary = mapper.selectUserWindowTraffic(1L, fromDay, throughDay);
                assertEquals(4L, summary.getSentTrafficSelfReport());
                assertEquals(1L, summary.getReceivedTrafficSelfReport());
                assertEquals(3L, summary.getSentTrafficOtherAck());
                assertEquals(2L, summary.getReceivedTrafficOtherAck());
                assertNull(mapper.selectUserWindowTraffic(99L, fromDay, throughDay));
            }
        }
    }
}
