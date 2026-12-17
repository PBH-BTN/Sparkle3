package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.converter.InetAddressTypeHandler;
import com.ghostchu.btn.sparkle.converter.JsonbTypeHandler;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ResultMap;
import org.apache.ibatis.mapping.ResultMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SwarmTrackerMapperXmlTest {
    @Test
    void geoIpUpsertStatementsParse() throws Exception {
        Configuration configuration = configuration();

        assertNotNull(configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.upsert"
        ));
        assertNotNull(configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.batchUpsert"
        ));
    }

    @Test
    void trafficSummaryAggregatesWholeScopeIntoOneRow() throws Exception {
        MappedStatement statement = configuration().getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.sumPeerIpTraffic"
        );
        BoundSql boundSql = statement.getBoundSql(Map.of(
                "afterTimestamp", OffsetDateTime.now().minusHours(1),
                "peerIp", "114.224.127.0/24"
        ));

        String sql = normalize(boundSql.getSql());
        assertFalse(sql.contains("GROUP BY"),
                "CIDR 查询必须汇总范围内全部 peer 的流量，不能按 peer_ip 分组返回多行");
        assertTrue(sql.contains("SUM("));
    }

    @Test
    void deferredPrefixPaginationStatementsAndResultMapParse() throws Exception {
        Configuration configuration = configuration();
        QueryWrapper<SwarmTracker> wrapper = new QueryWrapper<SwarmTracker>()
                .apply("peer_id ~>=~ {0}", "-XL0020-")
                .apply("peer_id ~<~ {0}", "-XL0020.");

        MappedStatement countStatement = configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.countByFilter"
        );
        String countSql = normalize(countStatement.getBoundSql(Map.of("ew", wrapper)).getSql());
        assertTrue(countSql.contains("SELECT COUNT(*) FROM SWARM_TRACKER WHERE"));
        assertTrue(countSql.contains("PEER_ID ~>=~ ?"));
        assertTrue(countSql.contains("PEER_ID ~<~ ?"));

        MappedStatement pageStatement = configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.selectPageByDeferredIds"
        );
        var sort = new SwarmTrackerMapper.SqlSortOrder("last_time_seen", true, true);
        String pageSql = normalize(pageStatement.getBoundSql(Map.of(
                "ew", wrapper,
                "sort", sort,
                "limit", 100L,
                "offset", 0L
        )).getSql());
        assertTrue(pageSql.contains("WITH PAGE_IDS AS MATERIALIZED"));
        assertTrue(pageSql.contains("ORDER BY LAST_TIME_SEEN + INTERVAL '0 SECONDS' DESC, ID DESC"));
        assertTrue(pageSql.contains("JOIN SWARM_TRACKER S ON S.ID = P.ID"));
        assertTrue(pageSql.contains("ORDER BY S.LAST_TIME_SEEN DESC, S.ID DESC"));

        ResultMap resultMap = configuration.getResultMap(
                "com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper.swarmTrackerResultMap"
        );
        assertEquals(18, resultMap.getResultMappings().size());
        ResultMapping geoIp = resultMap.getResultMappings().stream()
                .filter(mapping -> "peer_geoip".equals(mapping.getColumn()))
                .findFirst()
                .orElseThrow();
        assertEquals(JsonbTypeHandler.class, geoIp.getTypeHandler().getClass());
        ResultMapping peerIp = resultMap.getResultMappings().stream()
                .filter(mapping -> "peer_ip".equals(mapping.getColumn()))
                .findFirst()
                .orElseThrow();
        assertEquals(InetAddressTypeHandler.class, peerIp.getTypeHandler().getClass());
    }

    private Configuration configuration() throws Exception {
        String resource = "mapper/SwarmTrackerMapper.xml";
        Configuration configuration = new Configuration();
        configuration.getTypeHandlerRegistry().register(InetAddressTypeHandler.class);

        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private String normalize(String sql) {
        return sql.replaceAll("\\s+", " ").trim().toUpperCase();
    }
}
