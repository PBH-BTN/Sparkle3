package com.ghostchu.btn.sparkle.service.retention;

import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.ghostchu.btn.sparkle.mapper.AdminStorageMapper;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper;
import com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BatchDeleteCtidTest {
    private final BlockAttackInnerInterceptor blockAttack = new BlockAttackInnerInterceptor();

    @Test
    void annotatedMapperBatchDeletesUseCtidAndPassBlockAttackInterceptor() throws Exception {
        String swarmSql = String.join("\n", SwarmTrackerMapper.class
                .getMethod("deleteExpiredBatch", OffsetDateTime.class, int.class)
                .getAnnotation(Delete.class).value());
        String heartbeatSql = String.join("\n", UserAppsHeartbeatMapper.class
                .getMethod("deleteExpiredBatch", OffsetDateTime.class, int.class)
                .getAnnotation(Delete.class).value());
        String banHistorySql = String.join("\n", AdminStorageMapper.class
                .getMethod("deleteBanHistoryBeforeBatch", OffsetDateTime.class, int.class)
                .getAnnotation(Update.class).value());

        for (String raw : List.of(swarmSql, heartbeatSql, banHistorySql)) {
            assertThat(raw).contains("ctid");
            String normalized = raw.replaceAll("#\\{[^}]+}", "?");
            blockAttack.parserSingle(normalized, null);
        }
        assertThat(banHistorySql).contains("tableoid", "ctid");
    }

    @Test
    void xmlMapperBatchDeletesUseCtidAndPassBlockAttackInterceptor() throws Exception {
        Configuration configuration = new Configuration();
        for (String resource : List.of("mapper/BanSubmissionGuardMapper.xml", "mapper/CareerBatchMapper.xml")) {
            try (var input = getClass().getClassLoader().getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
        Map<String, Object> params = Map.of(
                "limit", 5000,
                "day", LocalDate.now(ZoneOffset.UTC),
                "cutoff", OffsetDateTime.now(ZoneOffset.UTC)
        );
        List<String> statements = List.of(
                "com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.clearReplayDaysBatch",
                "com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.deleteReplayDaysBeforeBatch",
                "com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.clearEventsBatch",
                "com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.deleteExpiredTargets",
                "com.ghostchu.btn.sparkle.mapper.CareerBatchMapper.deleteExpiredEvents",
                "com.ghostchu.btn.sparkle.mapper.CareerBatchMapper.deleteExpiredCheckpoints"
        );
        for (String statementId : statements) {
            String sql = configuration.getMappedStatement(statementId).getBoundSql(params).getSql();
            assertThat(sql).as(statementId).contains("ctid");
            blockAttack.parserSingle(sql, null);
        }
    }

    @Test
    void swarmWindowBatchDeleteUsesCtid() throws Exception {
        Configuration configuration = new Configuration();
        try (var input = getClass().getClassLoader().getResourceAsStream("mapper/DataRetentionMapper.xml")) {
            new XMLMapperBuilder(input, configuration, "mapper/DataRetentionMapper.xml", configuration.getSqlFragments()).parse();
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Map<String, Object> params = Map.of(
                "windowStart", now.minusDays(10),
                "windowEnd", now.minusDays(9),
                "cutoff", now.minusDays(3),
                "limit", 5000
        );
        String sql = configuration.getMappedStatement("com.ghostchu.btn.sparkle.mapper.DataRetentionMapper.deleteSwarmTrackerWindowBatch")
                .getBoundSql(params).getSql();
        assertThat(sql)
                .contains("SELECT ctid FROM public.swarm_tracker")
                .contains("WHERE s.ctid = e.ctid");

        DataRetentionMapper mapper = mock(DataRetentionMapper.class);
        when(mapper.deleteSwarmTrackerWindowBatch(any(), any(), any(), any(), any(), any(Integer.class))).thenReturn(10);
        var executor = new DataRetentionCleanupExecutor(mapper);
        int deleted = executor.deleteSwarmTrackerWindowBatch(
                now.minusDays(10),
                now.minusDays(9),
                now.minusDays(3),
                RetentionFilterCompiler.CompiledPredicate.all(),
                5000
        );
        assertThat(deleted).isEqualTo(10);
        verify(mapper).deleteSwarmTrackerWindowBatch(now.minusDays(10), now.minusDays(9), now.minusDays(3), null, List.of(), 5000);
    }
}
