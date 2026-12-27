package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class TorrentNameCryptoService {
    static final String KEY = "sparkle.torrent.name-encryption-key";
    private static final String PREFIX = "enc:v1:";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DatabaseConfigService config;
    private volatile String cachedRawKey;
    private volatile SecretKey cachedKey;

    @Nullable
    public String encrypt(@Nullable String plaintext) {
        if (plaintext == null || plaintext.isEmpty() || plaintext.startsWith(PREFIX)) {
            return plaintext;
        }
        try {
            SecretKey key = resolveKey();
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[IV_LENGTH + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, IV_LENGTH);
            System.arraycopy(encrypted, 0, combined, IV_LENGTH, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to encrypt torrent name", e);
        }
    }

    @Nullable
    public String decrypt(@Nullable String stored) {
        if (stored == null || stored.isEmpty() || !stored.startsWith(PREFIX)) {
            return stored;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (combined.length <= IV_LENGTH) {
                return stored;
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            byte[] ciphertext = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, IV_LENGTH, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, resolveKey(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            log.warn("Failed to decrypt torrent name ({})", e.getClass().getSimpleName());
            return stored;
        }
    }

    private SecretKey resolveKey() {
        String raw = config.getRawValues(List.of(KEY)).getOrDefault(KEY, "");
        String override = config.getExternalOverride(KEY, raw);
        if (override != null) raw = override;
        raw = raw.strip();
        if (raw.isEmpty()) {
            synchronized (this) {
                raw = config.getRawValues(List.of(KEY)).getOrDefault(KEY, "").strip();
                if (raw.isEmpty()) {
                    byte[] bytes = new byte[32];
                    RANDOM.nextBytes(bytes);
                    raw = Base64.getEncoder().encodeToString(bytes);
                    try {
                        config.updateSensitive(KEY, raw, null);
                    } catch (BusinessException e) {
                        throw new IllegalStateException("Failed to initialize torrent name encryption key", e);
                    }
                }
            }
        }
        if (raw.equals(cachedRawKey) && cachedKey != null) {
            return cachedKey;
        }
        byte[] keyBytes = Base64.getDecoder().decode(raw);
        if (keyBytes.length != 16 && keyBytes.length != 24 && keyBytes.length != 32) {
            throw new IllegalStateException("Invalid AES key length for " + KEY + ": " + keyBytes.length);
        }
        SecretKey key = new SecretKeySpec(keyBytes, "AES");
        cachedRawKey = raw;
        cachedKey = key;
        return key;
    }
}
