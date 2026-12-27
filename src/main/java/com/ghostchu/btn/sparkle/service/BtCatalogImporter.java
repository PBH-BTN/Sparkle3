package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings.Node;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper.Metadata;
import com.ghostchu.btn.sparkle.util.InfoHashUtil;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Service
public class BtCatalogImporter {
    private static final long MAX_BYTES = 256L << 20;
    private final BtExtensionMapper mapper;
    private final RedisTemplate<String, String> redis;
    private final BtClassifierService classifier;

    public BtCatalogImporter(BtExtensionMapper mapper, BtClassifierService classifier,
                             @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis) {
        this.mapper = mapper;
        this.classifier = classifier;
        this.redis = redis;
    }

    void download(Node node) throws IOException, SQLException {
        var connection = BtExtensionService.connect(node, "catalog", new byte[0]);
        try {
            int status = connection.getResponseCode();
            if (status == 204) return;
            long size = connection.getContentLengthLong();
            if (status != 200 || size < 512 || size > MAX_BYTES) throw new IOException("Invalid catalog response");
            Path path = Files.createTempFile("bnsp-", ".sqlite");
            try {
                try (var input = connection.getInputStream(); var output = Files.newOutputStream(path)) {
                    if (input.transferTo(output) != size) throw new IOException("Incomplete catalog");
                }
                read(path);
            } finally {
                Files.deleteIfExists(path);
            }
        } finally {
            connection.disconnect();
        }
    }

    private void read(Path path) throws SQLException {
        var policy = classifier.forImport();
        try (var db = DriverManager.getConnection("jdbc:sqlite:" + path.toUri() + "?mode=ro&immutable=1");
             var sql = db.createStatement()) {
            sql.execute("PRAGMA trusted_schema=OFF");
            sql.execute("PRAGMA query_only=ON");
            try (var schema = sql.executeQuery("""
                    SELECT 1 FROM sqlite_schema WHERE name='torrents' AND type='table'
                    AND sql LIKE 'CREATE TABLE %'
                    """)) {
                if (!schema.next()) throw new SQLException("Invalid catalog schema");
            }
            try (var rows = sql.executeQuery("""
                    SELECT info_hash, name, size FROM torrents
                    WHERE typeof(info_hash)='text' AND length(info_hash)=40
                      AND typeof(name)='text' AND length(CAST(name AS blob)) BETWEEN 1 AND 1024
                      AND typeof(size)='integer' AND size>0
                    """)) {
                var batch = new ArrayList<Metadata>(500);
                while (rows.next()) {
                    String hash = rows.getString(1);
                    String name = rows.getString(2).strip();
                    if (!hash.matches("[0-9a-f]{40}") || name.isBlank() || name.indexOf(0) >= 0) continue;
                    long size = rows.getLong(3);
                    batch.add(new Metadata(InfoHashUtil.getHashedIdentifier(hash), hash, name, size,
                            policy.tagsForImport(name, size)));
                    if (batch.size() == 500) {
                        apply(batch);
                        batch.clear();
                    }
                }
                if (!batch.isEmpty()) apply(batch);
            }
        }
    }

    private void apply(List<Metadata> batch) {
        var changed = mapper.enrich(batch);
        if (!changed.isEmpty()) {
            String prefix = RedisKeyConstant.TORRENT_META_PREFIX.getKey();
            redis.delete(changed.stream().map(id -> prefix + id).toList());
        }
    }
}
