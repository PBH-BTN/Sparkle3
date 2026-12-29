package com.ghostchu.btn.sparkle.service.signature;

import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.stream.Stream;

@Slf4j
@Service
public class SignatureDiskCache {
    private static final double SOFT_REFRESH_RATIO = 0.20;
    private final Path directory;

    public SignatureDiskCache(
            @Value("${sparkle.signature.cache-directory:data/usersignatures}") String directory
    ) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.directory);
        } catch (IOException ex) {
            log.warn("Could not initialize signature disk cache directory {}: {}", this.directory, ex.getMessage());
        }
    }

    public Path directory() {
        return directory;
    }

    public @Nullable CachedFile get(String cacheKey) {
        String base = sha256(cacheKey);
        Path dataFile = dataFile(base);
        Path metaFile = metaFile(base);
        if (!Files.isRegularFile(dataFile) || !Files.isRegularFile(metaFile)) {
            return null;
        }
        try {
            Meta meta = readMeta(metaFile);
            if (meta == null) {
                deletePair(dataFile, metaFile);
                return null;
            }
            long now = System.currentTimeMillis();
            if (meta.expiresAtMs() <= now) {
                deletePair(dataFile, metaFile);
                return null;
            }
            byte[] bytes = Files.readAllBytes(dataFile);
            int remaining = (int) Math.max(0L, (meta.expiresAtMs() - now) / 1000L);
            boolean needsSoftRefresh = now >= meta.softRefreshAtMs();
            return new CachedFile(bytes, meta.contentType(), meta.etag(), remaining, needsSoftRefresh);
        } catch (Exception ex) {
            log.debug("Failed reading signature disk cache entry {}: {}", base, ex.getMessage());
            deletePair(dataFile, metaFile);
            return null;
        }
    }

    public void put(String cacheKey, byte[] bytes, String contentType, String etag, int ttlSeconds) {
        if (bytes == null || bytes.length == 0 || ttlSeconds <= 0) {
            return;
        }
        String base = sha256(cacheKey);
        Path dataFile = dataFile(base);
        Path metaFile = metaFile(base);
        long now = System.currentTimeMillis();
        long ttlMs = ttlSeconds * 1000L;
        long expiresAt = now + ttlMs;
        long softRefreshAt = expiresAt - Math.max(5_000L, (long) (ttlMs * SOFT_REFRESH_RATIO));
        String safeMeta = expiresAt + "\n" + softRefreshAt + "\n" + contentType + "\n" + etag;

        try {
            Files.createDirectories(directory);
            writeAtomic(dataFile, bytes);
            writeAtomic(metaFile, safeMeta.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            log.warn("Failed writing signature disk cache entry {}: {}", base, ex.getMessage());
        }
    }

    public long clearAll() {
        if (!Files.isDirectory(directory)) {
            return 0L;
        }
        long deleted = 0L;
        try (Stream<Path> stream = Files.list(directory)) {
            for (Path file : stream.toList()) {
                if (!Files.isRegularFile(file)) continue;
                try {
                    if (Files.deleteIfExists(file)) {
                        deleted++;
                    }
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ex) {
            log.warn("Failed clearing signature disk cache directory {}: {}", directory, ex.getMessage());
        }
        return deleted;
    }

    public long cleanupExpired() {
        if (!Files.isDirectory(directory)) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        long removed = 0L;
        try (Stream<Path> stream = Files.list(directory)) {
            for (Path file : stream.toList()) {
                if (!Files.isRegularFile(file)) continue;
                String name = file.getFileName().toString();
                if (name.endsWith(".tmp")) {
                    try {
                        if (now - Files.getLastModifiedTime(file).toMillis() > 300_000L
                                && Files.deleteIfExists(file)) {
                            removed++;
                        }
                    } catch (IOException ignored) {
                    }
                    continue;
                }
                if (!name.endsWith(".meta")) continue;
                String base = name.substring(0, name.length() - ".meta".length());
                Path dataFile = dataFile(base);
                Meta meta = readMeta(file);
                if (meta == null || meta.expiresAtMs() <= now || !Files.isRegularFile(dataFile)) {
                    removed += deletePair(dataFile, file);
                }
            }
        } catch (IOException ex) {
            log.warn("Failed cleaning expired signature disk cache files: {}", ex.getMessage());
        }
        return removed;
    }

    private Path dataFile(String base) {
        return directory.resolve(base + ".bin");
    }

    private Path metaFile(String base) {
        return directory.resolve(base + ".meta");
    }

    private static Meta readMeta(Path metaFile) {
        try {
            String[] lines = Files.readString(metaFile, StandardCharsets.UTF_8).split("\n");
            if (lines.length < 4) return null;
            return new Meta(
                    Long.parseLong(lines[0].trim()),
                    Long.parseLong(lines[1].trim()),
                    lines[2].trim(),
                    lines[3].trim()
            );
        } catch (Exception ex) {
            return null;
        }
    }

    private static long deletePair(Path dataFile, Path metaFile) {
        long count = 0L;
        try {
            if (Files.deleteIfExists(dataFile)) count++;
        } catch (IOException ignored) {
        }
        try {
            if (Files.deleteIfExists(metaFile)) count++;
        } catch (IOException ignored) {
        }
        return count;
    }

    private void writeAtomic(Path target, byte[] bytes) throws IOException {
        Path temp = Files.createTempFile(directory, "sig-", ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private record Meta(long expiresAtMs, long softRefreshAtMs, String contentType, String etag) {
    }

    public record CachedFile(
            byte[] bytes,
            String contentType,
            String etag,
            int remainingSeconds,
            boolean needsSoftRefresh
    ) {
    }
}
