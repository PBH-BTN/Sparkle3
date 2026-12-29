package com.ghostchu.btn.sparkle.service.signature;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignatureDiskCacheTest {
    @TempDir
    Path tempDir;

    @Test
    void writesReadsAndCleansUpExpiredWebpFiles() throws Exception {
        SignatureDiskCache cache = new SignatureDiskCache(tempDir.toString());
        byte[] webp = new byte[]{82, 73, 70, 70, 1, 2, 3, 4};

        cache.put("sig:c:1", webp, "image/webp", "\"e1\"", 2);
        var hit = cache.get("sig:c:1");
        assertNotNull(hit);
        assertArrayEquals(webp, hit.bytes());
        assertEquals("image/webp", hit.contentType());

        long removedEarly = cache.cleanupExpired();
        assertEquals(0L, removedEarly);

        Thread.sleep(2_100L);
        long removedExpired = cache.cleanupExpired();
        assertTrue(removedExpired >= 2L);
        assertNull(cache.get("sig:c:1"));
    }
}
