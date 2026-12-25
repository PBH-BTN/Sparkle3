package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.entity.BanHistory;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BanHistoryMapperXmlTest {
    @Test
    void statementsParse() throws Exception {
        Configuration configuration = configuration();

        assertNotNull(configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.BanHistoryMapper.batchInsert"
        ));
        assertNotNull(configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.BanHistoryMapper.sumPeerIpTraffic"
        ));
        assertNotNull(configuration.getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.BanHistoryMapper.countPeerTorrents"
        ));
    }

    @Test
    void batchInsertEmitsSingleMultiRowInsert() throws Exception {
        MappedStatement statement = configuration().getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.BanHistoryMapper.batchInsert"
        );
        BoundSql boundSql = statement.getBoundSql(Map.of(
                "list", List.of(new BanHistory(), new BanHistory())
        ));
        String sql = normalize(boundSql.getSql());
        assertTrue(sql.startsWith("INSERT INTO BAN_HISTORY"));
        assertEquals(36, boundSql.getParameterMappings().size());
    }

    @Test
    void trafficSummaryAggregatesWholeScopeIntoOneRow() throws Exception {
        MappedStatement statement = configuration().getMappedStatement(
                "com.ghostchu.btn.sparkle.mapper.BanHistoryMapper.sumPeerIpTraffic"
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
    void rankingFiltersBeforeGroupingAndCountsAllCities() throws Exception {
        var filters = new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<>()
                .in("module_name", java.util.List.of("first", "second"))
                .ge("populate_time", OffsetDateTime.now().minusHours(24))
                .lt("populate_time", OffsetDateTime.now());
        var statement = configuration().getMappedStatement(BanHistoryMapper.class.getName() + ".rankNetworks");
        var bound = statement.getBoundSql(Map.of("ew", filters, "ipv4Prefix", 24, "ipv6Prefix", 56));
        var sql = normalize(bound.getSql());
        assertTrue(sql.contains("WHEN 4 THEN ? ELSE ?"));
        assertTrue(sql.contains("MODULE_NAME IN") && sql.indexOf("WHERE") < sql.indexOf("GROUP BY"));
        assertTrue(sql.contains("SUM(HITS) OVER (PARTITION BY SUBNET)"));
        assertTrue(sql.contains("ORDER BY BANS DESC, SUBNET"));
        assertEquals(6, bound.getParameterMappings().size());
    }

    private Configuration configuration() throws Exception {
        String resource = "mapper/BanHistoryMapper.xml";
        Configuration configuration = new Configuration();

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
