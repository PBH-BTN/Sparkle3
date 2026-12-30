package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalyseMassDownloadMapperXmlTest {
    @Test
    void analyseRuleMapperContainsOptimizedStatements() throws Exception {
        String resource = "mapper/AnalyseRuleMapper.xml";
        Configuration configuration = new Configuration();

        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input);
            byte[] xml = input.readAllBytes();
            new XMLMapperBuilder(
                    new ByteArrayInputStream(xml),
                    configuration,
                    resource,
                    configuration.getSqlFragments()
            ).parse();

            String mapper = new String(xml, StandardCharsets.UTF_8);
            String byModule = extractSelect(mapper, "analyseByModule");
            assertFalse(byModule.contains("peer_geoip"));
            assertFalse(byModule.contains("ORDER BY"));

            String massCandidates = extractSelect(mapper, "analyseMassDownloadCandidates");
            assertFalse(massCandidates.contains("DISTINCT ON"));
            assertFalse(massCandidates.contains("MATERIALIZED"));
            assertTrue(massCandidates.contains("WHEN #{ipv4Prefix} = 32 THEN host(swarm.peer_ip)"));
            assertTrue(massCandidates.contains("swarm.userapps_id IS NOT NULL"));
            assertTrue(massCandidates.contains("HAVING SUM(swarm.to_peer_traffic) &gt; #{thresholdDownload}"));

            String massRange = extractSelect(mapper, "analyseMassDownloadByRange");
            assertTrue(massRange.contains("swarm.peer_ip &gt;= #{startIp}::inet"));
            assertTrue(massRange.contains("swarm.peer_ip &lt;= #{endIp}::inet"));

            String overCandidates = extractSelect(mapper, "analyseOverDownloadedCandidates");
            assertTrue(overCandidates.contains("to_peer_traffic &gt; 0"));
            assertTrue(overCandidates.contains("HAVING SUM(to_peer_traffic - from_peer_traffic) &gt; #{thresholdTraffic}"));

            String overByCandidate = extractSelect(mapper, "analyseOverDownloadedByCandidate");
            assertTrue(overByCandidate.contains("a.pure_upload &gt; #{thresholdTraffic}"));
            assertTrue(overByCandidate.contains("a.pure_upload &gt; (t.size::numeric * #{thresholdRatio})"));

            String concurrent = extractSelect(mapper, "analyseConcurrentDownload");
            assertTrue(concurrent.contains("to_peer_traffic &gt; 0"));
            assertTrue(concurrent.contains("HAVING COUNT(DISTINCT torrent_id) &gt;= #{thresholdConcurrent}"));
            assertTrue(concurrent.contains("AND COUNT(DISTINCT userapps_id) &gt;= #{thresholdUserapps}"));

            String gopeedBan = extractSelect(mapper, "analyseGopeeddevIdentityBanHistory");
            assertTrue(gopeedBan.contains("peer_client_name LIKE 'Gopeed%'"));
            assertTrue(gopeedBan.contains("peer_id NOT LIKE '-GP%'"));

            String gopeedSwarm = extractSelect(mapper, "analyseGopeeddevIdentitySwarmTracker");
            assertTrue(gopeedSwarm.contains("peer_client_name LIKE 'Gopeed%'"));
            assertTrue(gopeedSwarm.contains("peer_id NOT LIKE '-GP%'"));

            String rainBan = extractSelect(mapper, "analyseRain000IdentityBanHistory");
            assertTrue(rainBan.contains("peer_client_name LIKE 'Rain 0.0.0%'"));
            assertTrue(rainBan.contains("peer_id NOT LIKE '-RN%'"));

            String dcBan = extractSelect(mapper, "analyseDatacenterHighRiskBanHistory");
            assertTrue(dcBan.contains("peer_geoip @> '{\"netType\": \"数据中心\"}'::jsonb"));
        }

        String[] requiredStatements = {
                "setLocalWorkMem",
                "setLocalHashMemMultiplier",
                "analyseByModule",
                "analyseMassDownloadCandidates",
                "analyseMassDownloadByRange",
                "analyseOverDownloadedCandidates",
                "analyseOverDownloadedByCandidate",
                "analyseConcurrentDownload",
                "analyseGopeeddevIdentityBanHistory",
                "analyseGopeeddevIdentitySwarmTracker"
        };
        for (String statement : requiredStatements) {
            assertNotNull(
                    configuration.getMappedStatement("com.ghostchu.btn.sparkle.mapper.AnalyseRuleMapper." + statement),
                    "Missing statement: " + statement
            );
        }
    }

    private String extractSelect(String xml, String id) {
        String marker = "<select id=\"" + id + "\"";
        int start = xml.indexOf(marker);
        assertTrue(start >= 0, "Missing select id: " + id);
        int end = xml.indexOf("</select>", start);
        assertTrue(end > start, "Unterminated select id: " + id);
        return xml.substring(start, end);
    }
}
