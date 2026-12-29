package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings.Node;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.google.common.io.ByteStreams;
import com.google.common.io.CountingInputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

@Service
@RequiredArgsConstructor
public class BtCatalogImporter {
    private static final long MAX_BYTES = 256L << 20;
    private final SparkleMqService mq;

    record Entry(String hash, String name, long size) {}
    record Batch(List<Entry> entries) {}

    void download(Node node) throws IOException, SQLException {
        var connection = BtExtensionService.connect(node, "catalog", new byte[0]);
        try {
            int status = connection.getResponseCode();
            if (status == 204) return;
            long size = connection.getContentLengthLong();
            String encoding = connection.getContentEncoding();
            boolean gzip = "gzip".equalsIgnoreCase(encoding);
            if (status != 200 || size > MAX_BYTES || (!gzip && encoding != null && !"identity".equalsIgnoreCase(encoding))) {
                throw new IOException("Invalid catalog response");
            }
            Path path = Files.createTempFile("bnsp-", ".sqlite");
            try {
                // Chunked gzip responses have no known length. Bound both the wire and the decoded file.
                try (var wire = new CountingInputStream(ByteStreams.limit(connection.getInputStream(), MAX_BYTES + 1));
                     var input = gzip ? new GZIPInputStream(wire, 32768) : wire;
                     var output = Files.newOutputStream(path)) {
                    long decoded = ByteStreams.limit(input, MAX_BYTES + 1).transferTo(output);
                    if (decoded < 512 || decoded > MAX_BYTES || wire.read() != -1 || wire.getCount() > MAX_BYTES
                            || (size >= 0 && wire.getCount() != size)) {
                        throw new IOException("Incomplete or oversized catalog");
                    }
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
                var batch = new ArrayList<Entry>(500);
                while (rows.next()) {
                    String hash = rows.getString(1);
                    String name = rows.getString(2).strip();
                    if (!hash.matches("[0-9a-f]{40}") || name.isBlank() || name.indexOf(0) >= 0) continue;
                    long size = rows.getLong(3);
                    batch.add(new Entry(hash, name, size));
                    if (batch.size() == 500) {
                        publish(batch);
                        batch.clear();
                    }
                }
                if (!batch.isEmpty()) publish(batch);
            }
        }
    }

    private void publish(List<Entry> batch) {
        mq.sendJson(mq.topic(SparkleMqTopics.BTN_CATALOG_IMPORT), null, null, new Batch(List.copyOf(batch)));
    }
}
