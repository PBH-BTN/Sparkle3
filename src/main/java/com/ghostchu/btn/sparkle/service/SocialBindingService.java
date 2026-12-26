package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class SocialBindingService {
    private final JdbcTemplate jdbc;
    private final ClientRegistrationRepository clients;
    private final UserMapper users;
    private final UserAccountDeletionService deletion;

    public record State(String key, String name, boolean enabled, String brand) {}

    public List<State> states() {
        return jdbc.query("""
                SELECT instance_key, display_name, usable FROM social_login_provider
                WHERE archived_at IS NULL AND active_version IS NOT NULL ORDER BY sort_order, instance_key
                """, (rs, row) -> new State(rs.getString(1), rs.getString(2), rs.getBoolean(3),
                SocialLoginService.brand(clients, rs.getString(1))));
    }

    public void requireEnabled(String key) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM social_login_provider WHERE instance_key = ? AND usable)",
                Boolean.class, key))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @Transactional
    public void toggle(long uid, String key, boolean enabled) {
        jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class);
        if (!AdminPolicy.isAdmin(active(uid))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!enabled) {
            var choices = jdbc.queryForList("""
                    SELECT p.instance_key FROM social_login_provider p JOIN user_rel r ON r.platform = p.instance_key
                    WHERE p.usable AND p.instance_key <> ? AND r.bind_user_id = ? AND r.platform_user_id <> '0'
                    ORDER BY p.instance_key
                    """, String.class, key, uid);
            String replacement = choices.stream().filter(k -> clients.findByRegistrationId(k) != null)
                    .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
            jdbc.update("""
                    UPDATE social_login_policy SET protected_provider =
                    (SELECT id FROM social_login_provider WHERE instance_key = ?) WHERE singleton
                    """, replacement);
        } else if (clients.findByRegistrationId(key) == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (jdbc.update("""
                UPDATE social_login_provider SET enabled = ? WHERE instance_key = ?
                AND active_version IS NOT NULL AND archived_at IS NULL AND allow_login
                """, enabled, key) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        log.info("Administrator {} set login instance {} enabled={}", uid, key, enabled);
    }

    public record Option(String key, String name, boolean bound, boolean enabled, String brand) {}

    public List<Option> options(long uid, boolean unpublished) {
        var result = new ArrayList<Option>();
        if (!(clients instanceof Iterable<?> registrations)) return result;
        var user = users.selectById(uid);
        if (user == null || user.isSuspended()) return result;
        for (Object value : registrations) {
            if (!(value instanceof ClientRegistration client)) continue;
            String key = client.getRegistrationId();
            if (!key.matches("[a-z][a-z0-9_-]{0,63}")) continue;
            var active = jdbc.queryForList("""
                    SELECT display_name FROM social_login_provider
                    WHERE instance_key = ? AND usable AND allow_binding
                    """, String.class, key);
            if (unpublished != active.isEmpty()) continue;
            if (unpublished && (!AdminPolicy.isAdmin(user) || key.equals("github")
                    || Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM social_login_provider WHERE instance_key = ?)", Boolean.class, key)))) continue;
            boolean bound = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM user_rel WHERE bind_user_id = ? AND platform = ?
                                   AND platform_user_id <> '0')
                    """, Boolean.class, uid, key));
            result.add(new Option(key, active.isEmpty() ? client.getClientName() : active.getFirst(),
                    bound, !active.isEmpty(), SocialLoginService.brand(clients, key)));
        }
        return result;
    }

    @Transactional
    public User authenticate(String key, OAuth2User principal, Long bindUser, boolean verify) {
        if (verify && bindUser == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var identity = identify(key, principal);
        var client = clients.findByRegistrationId(key);
        var details = client.getProviderDetails();
        boolean oidc = client.getScopes().contains("openid");
        String field = details.getUserInfoEndpoint().getUserNameAttributeName();
        if (bindUser != null) {
            jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class);
            User owner = active(bindUser);
            if (verify) {
                if (!AdminPolicy.isAdmin(owner)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                jdbc.update("""
                        INSERT INTO social_login_provider(instance_key, provider_type, display_name, callback_path)
                        VALUES (?, ?, ?, ?) ON CONFLICT (instance_key) DO NOTHING
                        """, key, oidc ? "OIDC" : "OAUTH2", client.getClientName(), "/login/oauth2/code/" + key);
                jdbc.update("""
                        INSERT INTO social_login_provider_config(provider_id, version, settings, verified_at)
                        SELECT id, 1, jsonb_build_object('source','deployment','client',?::text,
                                'authorization',?::text,'subject',?::text), now()
                        FROM social_login_provider WHERE instance_key = ? AND active_version IS NULL
                        ON CONFLICT DO NOTHING
                        """, client.getClientId(), details.getAuthorizationUri(), field, key);
                jdbc.update("""
                        UPDATE social_login_provider SET active_version = 1, enabled = false
                        WHERE instance_key = ? AND active_version IS NULL AND archived_at IS NULL
                        """, key);
                log.info("Administrator {} verified login instance {}", bindUser, key);
                return owner;
            }
        }
        boolean allowed = "github".equals(key) || Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM social_login_provider p JOIN social_login_provider_config c
                    ON p.id = c.provider_id AND c.version = p.active_version
                    WHERE p.instance_key = ? AND p.usable AND (? OR p.allow_binding)
                      AND c.settings->>'client' = ? AND c.settings->>'authorization' = ?
                      AND (c.settings->>'subject') IS NOT DISTINCT FROM ?::text)
                """, Boolean.class, key, bindUser == null, client.getClientId(), details.getAuthorizationUri(), field));
        requireEnabled(key);
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (bindUser != null) {
            int count = jdbc.update("""
                    INSERT INTO user_rel(platform, platform_user_id, issuer, bind_user_id, last_login_at)
                    SELECT ?, ?, ?, ?, now() WHERE NOT EXISTS (
                        SELECT 1 FROM user_rel WHERE platform = ? AND bind_user_id = ? AND platform_user_id <> '0')
                    ON CONFLICT DO NOTHING
                    """, key, identity.subject(), identity.issuer(), bindUser, key, bindUser);
            if (count != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
            log.info("Bound login instance {} for user {}", key, bindUser);
        }
        Long uid = jdbc.queryForObject("""
                SELECT bind_user_id FROM user_rel WHERE platform = ? AND platform_user_id = ?
                AND issuer IS NOT DISTINCT FROM ?::text
                """, Long.class, key, identity.subject(), identity.issuer());
        User user = active(Objects.requireNonNull(uid));
        jdbc.update("UPDATE \"user\" SET last_login_at = now() WHERE id = ?", uid);
        return user;
    }

    public boolean needsRegistration(SocialIdentity identity) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM social_login_provider p WHERE p.instance_key = ?
                  AND p.usable AND p.allow_registration AND NOT EXISTS (
                    SELECT 1 FROM user_rel WHERE platform = p.instance_key AND platform_user_id = ?))
                """, Boolean.class, identity.instance(), identity.subject()));
    }

    public SocialIdentity identify(String key, OAuth2User principal) {
        var client = Objects.requireNonNull(clients.findByRegistrationId(key));
        var details = client.getProviderDetails();
        boolean oidc = client.getScopes().contains("openid");
        var id = SocialIdentity.authenticated(oidc ? Provider.OIDC : Provider.OAUTH2, key, principal,
                details.getUserInfoEndpoint().getUserNameAttributeName());
        if (oidc && !Objects.equals(id.issuer(), details.getIssuerUri())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return id;
    }

    @Transactional
    public String unlink(long uid, String key, String recent) {
        jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class);
        User owner = active(uid);
        if (key.equals(recent) || clients.findByRegistrationId(recent) == null
                || !Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM user_rel r JOIN social_login_provider p ON p.instance_key = r.platform
                     WHERE r.bind_user_id = ? AND p.usable AND r.platform = ? AND r.platform_user_id <> '0')
                    """, Boolean.class, uid, recent))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (jdbc.update("DELETE FROM user_rel WHERE bind_user_id = ? AND platform = ? AND platform_user_id <> '0'",
                uid, key) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        log.info("Unlinked login instance {} for user {}", key, uid);
        return owner.getId().toString();
    }

    private User active(long uid) {
        var user = users.selectForUpdate(uid);
        var state = deletion.status(uid).state();
        if (user == null || user.isSuspended() || "PENDING".equals(state) || "COMPLETED".equals(state)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return user;
    }
}
