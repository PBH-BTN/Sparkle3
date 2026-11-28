package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.ApiTokenSummary;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreateApiTokenRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreatedApiToken;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserApiToken;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserAccountDeletionRequestMapper;
import com.ghostchu.btn.sparkle.mapper.UserApiTokenMapper;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserApiTokenService {
    private static final String TOKEN_PREFIX = "sbt_";
    private static final int DISPLAY_PREFIX_LENGTH = 12;
    private static final int MAX_TOKENS = 25;
    private static final int MAX_NAME_LENGTH = 80;
    private static final int SECRET_BYTES = 32;
    private static final Instant MAX_EXPIRATION = Instant.parse("9999-12-31T23:59:59.999999Z");
    private static final Pattern TOKEN_FORMAT = Pattern.compile(TOKEN_PREFIX + "[A-Za-z0-9_-]{43}");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder SECRET_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final UserApiTokenMapper tokenMapper;
    private final UserMapper userMapper;
    private final UserAccountDeletionRequestMapper deletionMapper;

    public Optional<SparkleUserDetails> authenticate(String token) {
        if (token == null || !TOKEN_FORMAT.matcher(token).matches()) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectByApiTokenHash(hash(token)))
                .filter(user -> !user.isSuspended())
                .map(user -> new SparkleUserDetails(user, null));
    }

    public List<ApiTokenSummary> list(long userId) throws BusinessException {
        requireActiveUser(userMapper.selectById(userId));
        return tokenMapper.findForUser(userId).stream().map(UserApiTokenService::summarize).toList();
    }

    @Transactional
    public CreatedApiToken create(long userId, CreateApiTokenRequest request) throws BusinessException {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_NAME_LENGTH
                || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Enter a token name of 1–80 characters.");
        }

        // Serialize quota checks and token creation for the same account across all application instances.
        requireActiveUser(userMapper.selectForUpdate(userId));
        var deletion = deletionMapper.selectById(userId);
        if (deletion != null && ("PENDING".equals(deletion.getStatus())
                || "COMPLETED".equals(deletion.getStatus()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "Tokens cannot be created while account deletion is in progress.");
        }

        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        OffsetDateTime expiresAt = request.expiresAt();
        if (expiresAt != null) {
            Instant expiration = expiresAt.toInstant().truncatedTo(ChronoUnit.MICROS);
            if (!expiration.isAfter(createdAt.toInstant()) || expiration.isAfter(MAX_EXPIRATION)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Choose a valid expiration time in the future.");
            }
            expiresAt = expiration.atOffset(ZoneOffset.UTC);
        }
        if (tokenMapper.countForUser(userId) >= MAX_TOKENS) {
            throw new BusinessException(HttpStatus.CONFLICT, "Revoke an existing token before creating another one.");
        }

        byte[] secret = new byte[SECRET_BYTES];
        SECURE_RANDOM.nextBytes(secret);
        String token = TOKEN_PREFIX + SECRET_ENCODER.encodeToString(secret);
        var entity = new UserApiToken()
                .setId(UUID.randomUUID())
                .setUserId(userId)
                .setName(name)
                .setPrefix(token.substring(0, DISPLAY_PREFIX_LENGTH))
                .setTokenHash(hash(token))
                .setCreatedAt(createdAt)
                .setExpiresAt(expiresAt);
        tokenMapper.insert(entity);
        log.info("Created API token {} for user {}", entity.getId(), userId);
        return new CreatedApiToken(entity.getId(), name, entity.getPrefix(), createdAt, expiresAt, token);
    }

    public void revoke(long userId, UUID id) throws BusinessException {
        requireActiveUser(userMapper.selectById(userId));
        if (tokenMapper.revoke(userId, id) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "API token not found.");
        }
        log.info("Revoked API token {} for user {}", id, userId);
    }

    private static void requireActiveUser(User user) throws BusinessException {
        if (user == null || user.isSuspended()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "This account cannot manage API tokens.");
        }
    }

    private static ApiTokenSummary summarize(UserApiToken token) {
        return new ApiTokenSummary(token.getId(), token.getName(), token.getPrefix(), token.getCreatedAt(),
                token.getExpiresAt());
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
