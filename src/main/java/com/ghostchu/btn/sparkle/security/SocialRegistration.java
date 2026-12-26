package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.mail.SmtpMailService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.Serializable;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
public class SocialRegistration {
    public static final String PENDING = "sparkle.social.pending";
    private static final String PREFIX = "sparkle:social:registration:";
    private final RedisTemplate<String, String> redis;
    private final IUserService users;
    private final JdbcTemplate jdbc;
    private final SmtpMailService mail;
    private final SecureRandom random = new SecureRandom();

    public SocialRegistration(@Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                              IUserService users, JdbcTemplate jdbc, SmtpMailService mail) {
        this.redis = redis;
        this.users = users;
        this.jdbc = jdbc;
        this.mail = mail;
    }

    public record Pending(SocialIdentity identity, int version, String nonce, long expiry) implements Serializable {}

    private Pending require(HttpSession session) {
        if (!(session.getAttribute(PENDING) instanceof Pending pending)
                || pending.expiry() <= Instant.now().getEpochSecond()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return pending;
    }

    public void send(HttpSession session, String email) {
        var pending = require(session);
        if (email == null || email.length() > 254 || !email.matches("[^@\\s,;<>]+@[^@\\s,;<>]+\\.[^@\\s,;<>]+")
                || email.toLowerCase(Locale.ROOT).endsWith("sparkle.system")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var ops = redis.opsForValue();
        if (!Boolean.TRUE.equals(ops.setIfAbsent(PREFIX + "rate:" + pending.nonce(), "1", Duration.ofMinutes(1)))
                || !Boolean.TRUE.equals(ops.setIfAbsent(PREFIX + "recipient:" + java.util.UUID.nameUUIDFromBytes(
                email.toLowerCase(Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "1", Duration.ofMinutes(1)))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        String code = Integer.toString(random.nextInt(100000, 1000000));
        try {
            mail.sendVerification(email, code);
        } catch (Exception failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        ops.set(PREFIX + pending.nonce(), code + ":" + email, Duration.ofMinutes(10));
    }

    @Transactional
    public User register(HttpSession session, String nickname, String email, String code) {
        var pending = require(session);
        if (nickname == null || nickname.isBlank() || nickname.length() > 64 || code == null || !code.matches("[0-9]{6}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!(code + ":" + email).equals(redis.opsForValue().getAndDelete(PREFIX + pending.nonce()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var identity = pending.identity();
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT usable AND allow_registration AND active_version = ? FROM social_login_provider WHERE instance_key = ? FOR SHARE
                """, Boolean.class, pending.version(), identity.instance()))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return users.registerIdentity(identity, nickname.strip(), "/img/anonymous-user.png", nickname.strip(), email);
    }
}
