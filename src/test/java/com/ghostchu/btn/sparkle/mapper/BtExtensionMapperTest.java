package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BtExtensionMapperTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "SPARKLE_FLYWAY_TEST_URL", matches = ".*/[^/?]*test[^/?]*")
    void combinesSourcesOncePerObservationAndBatch() throws Exception {
        var config = new Configuration();
        String path = "mapper/BtExtensionMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(path)) {
            new XMLMapperBuilder(stream, config, path, config.getSqlFragments()).parse();
        }
        try (var connection = DriverManager.getConnection(System.getenv("SPARKLE_FLYWAY_TEST_URL"),
                System.getenv("SPARKLE_FLYWAY_TEST_USER"), System.getenv("SPARKLE_FLYWAY_TEST_PASSWORD"));
             var sql = connection.createStatement();
             var session = new SqlSessionFactoryBuilder().build(config).openSession(connection)) {
            sql.execute("""
                    CREATE TEMP TABLE bt_extension_samples(bucket_time timestamptz NOT NULL, batch_id text NOT NULL,
                        extension_name text NOT NULL, sample_count bigint NOT NULL,
                        PRIMARY KEY (bucket_time, batch_id, extension_name));
                    CREATE TEMP TABLE bt_extension_local_rollups(hour_utc bigint PRIMARY KEY,
                        collected_at timestamptz NOT NULL DEFAULT NOW());
                    CREATE TEMP TABLE torrent(id bigint, private_torrent boolean, torrent_identifier text,
                        info_hash text, torrent_name text, size bigint);
                    CREATE TEMP TABLE bt_torrent_classification(torrent_id bigint PRIMARY KEY, tags jsonb NOT NULL);
                    CREATE TEMP TABLE ban_history(populate_time timestamptz, extensions jsonb);
                    CREATE TEMP TABLE swarm_tracker(last_time_seen timestamptz, torrent_id bigint, extensions jsonb);
                    INSERT INTO torrent VALUES (1,true,'private',null,null,0), (2,false,'public',null,null,0),
                        (3,false,'known',null,'original',100);
                    INSERT INTO ban_history VALUES (to_timestamp(3600),'["ut_pex","ut_pex"]'), (to_timestamp(7200),null);
                    INSERT INTO swarm_tracker VALUES (to_timestamp(3601),1,'["private"]'),(to_timestamp(3602),2,'["ut_pex"]');
                    """);
            var mapper = session.getMapper(BtExtensionMapper.class);
            var updates = java.util.List.of(
                    new BtExtensionMapper.Metadata("unknown", "aaa", "discard", 20L, null),
                    new BtExtensionMapper.Metadata("private", "abc", "ignored", 9L, null),
                    new BtExtensionMapper.Metadata("known", "def", "ignored", 9L, null),
                    new BtExtensionMapper.Metadata("public", "fed", "new", 9L, null));
            assertEquals(java.util.List.of("public"), mapper.enrich(updates));
            assertEquals(0, mapper.enrich(updates).size());
            try (var rows = sql.executeQuery("SELECT count(*) FROM torrent WHERE torrent_identifier='unknown'")) {
                rows.next();
                assertEquals(0, rows.getInt(1));
            }
            try (var rows = sql.executeQuery("SELECT torrent_name, size FROM torrent WHERE id=2")) {
                rows.next();
                assertEquals("new", rows.getString(1));
                assertEquals(9, rows.getLong(2));
            }
            sql.execute("INSERT INTO torrent VALUES (4,false,'tags-only',null,null,0)");
            var noName = java.util.List.of(new BtExtensionMapper.Metadata("tags-only", "abc", null, 55, "[\"tag\"]"));
            assertEquals(java.util.List.of("tags-only"), mapper.enrich(noName));
            assertEquals("[\"tag\"]", mapper.classifiedTags(4));
            try (var rows = sql.executeQuery("SELECT torrent_name, size FROM torrent WHERE id=4")) {
                rows.next();
                org.junit.jupiter.api.Assertions.assertNull(rows.getString(1));
                assertEquals(55, rows.getLong(2));
            }
            assertEquals(0, mapper.enrich(noName).size());
            mapper.enrich(java.util.List.of(new BtExtensionMapper.Metadata("tags-only", "abc", null, 55, "[]")));
            sql.execute("""
                    INSERT INTO torrent VALUES
                      (5,false,'negative',null,'existing',-1),
                      (6,false,'positive',null,null,100),
                      (7,false,'null-size',null,null,null)
                    """);
            mapper.enrich(java.util.List.of(
                    new BtExtensionMapper.Metadata("negative", "abc", "ignore", 11, null),
                    new BtExtensionMapper.Metadata("positive", "def", "filled", 999, "[\"film\"]"),
                    new BtExtensionMapper.Metadata("null-size", "ghi", "filled", 12, null)));
            try (var rows = sql.executeQuery("SELECT torrent_name, size FROM torrent WHERE id IN (5,6,7) ORDER BY id")) {
                rows.next();
                assertEquals("existing", rows.getString(1));
                assertEquals(11L, rows.getLong(2));
                rows.next();
                assertEquals("filled", rows.getString(1));
                assertEquals(100L, rows.getLong(2));
                rows.next();
                org.junit.jupiter.api.Assertions.assertNull(rows.getObject(2));
            }
            assertEquals("[\"film\"]", mapper.classifiedTags(6));
            mapper.enrich(java.util.List.of(new BtExtensionMapper.Metadata("positive", "def", null, 1, "[]")));
            var labels = java.util.List.of(
                    new BtExtensionMapper.Metadata("unknown", "aaa", "discard", 20L, "[\"film\"]"),
                    new BtExtensionMapper.Metadata("private", "abc", "ignored", 9L, "[\"film\"]"),
                    new BtExtensionMapper.Metadata("known", "def", "ignored", 9L, "[\"film\"]"));
            assertEquals(0, mapper.enrich(labels).size());
            assertEquals("[\"film\"]", mapper.classifiedTags(3));
            assertEquals(0, mapper.enrich(labels).size());
            assertEquals(0, mapper.enrich(updates).size());
            assertEquals("[\"film\"]", mapper.classifiedTags(3));
            assertEquals(0, mapper.enrich(java.util.List.of(
                    new BtExtensionMapper.Metadata("known", "def", "ignored", 9L, "[]"))).size());
            org.junit.jupiter.api.Assertions.assertNull(mapper.classifiedTags(3));
            try (var rows = sql.executeQuery("SELECT count(*) FROM bt_torrent_classification")) {
                rows.next();
                assertEquals(0, rows.getInt(1));
            }
            mapper.collect(1);
            mapper.collect(1);
            var remote = java.util.List.of(new BtExtensionMapper.ExtensionCount("ut_pex", 3));
            mapper.receive(1, "abc", remote);
            mapper.receive(1, "abc", remote);
            var points = mapper.trend(0, 23, 24, false);
            assertEquals(1, points.size());
            assertEquals(5, points.getFirst().total());
            assertEquals(0, points.getFirst().bucket());
            assertEquals(2, mapper.missing(4).getFirst());
            mapper.expire(2);
            assertEquals(2, mapper.missing(4).getFirst());
            assertEquals(1, mapper.missing(3).getFirst());
        }
    }
}
