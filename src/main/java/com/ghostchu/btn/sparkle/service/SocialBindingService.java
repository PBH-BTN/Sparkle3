package com.ghostchu.btn.sparkle.service;

import io.swagger.v3.oas.annotations.media.Schema;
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
    @org.springframework.beans.factory.annotation.Autowired
    private SocialCatalog catalog;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.context.ApplicationEventPublisher events;

    public record BindingChange(long uid, boolean linked) {}

    private boolean configured(String key) {
        if (clients.findByRegistrationId(key) != null) return true;
        if (catalog == null) return false;
        try {
            var version = catalog.version(key, 0);
            if (!version.verified()) return false;
            SocialCatalog.origin();
            catalog.secret(version);
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }

    public record State(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Button label") String name,
            @Schema(description = "Available for sign-in") boolean enabled,
            @Schema(description = "Built-in provider icon") String brand) {}

    public List<State> states() {
        return jdbc.query("""
                SELECT instance_key, display_name, usable, provider_type FROM social_login_provider
                WHERE archived_at IS NULL AND active_version IS NOT NULL ORDER BY sort_order, instance_key
                """, (rs, row) -> new State(rs.getString(1), rs.getString(2), rs.getBoolean(3),
                Objects.requireNonNullElse(SocialLoginService.brand(clients, rs.getString(1)),
                        rs.getString(4).toLowerCase(java.util.Locale.ROOT))));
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
            String replacement = choices.stream().filter(this::configured)
                    .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
            jdbc.update("""
                    UPDATE social_login_policy SET protected_provider =
                    (SELECT id FROM social_login_provider WHERE instance_key = ?) WHERE singleton
                    """, replacement);
        } else if (!configured(key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (jdbc.update("""
                UPDATE social_login_provider SET enabled = ? WHERE instance_key = ?
                AND active_version IS NOT NULL AND archived_at IS NULL AND allow_login
                """, enabled, key) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        log.info("Administrator {} set login instance {} enabled={}", uid, key, enabled);
    }

    public record Option(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Button label") String name,
            @Schema(description = "Whether this account is linked") boolean bound,
            @Schema(description = "Available for sign-in") boolean enabled,
            @Schema(description = "Built-in provider icon") String brand) {}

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
        if (!unpublished) result.addAll(jdbc.query("""
                SELECT p.instance_key, p.display_name, p.provider_type, EXISTS (
                    SELECT 1 FROM user_rel r WHERE r.platform=p.instance_key AND r.bind_user_id=? AND r.platform_user_id <> '0')
                FROM social_login_provider p JOIN social_login_provider_config c ON p.id=c.provider_id AND p.active_version=c.version
                WHERE c.settings->>'source'='managed' AND p.usable AND p.allow_binding ORDER BY p.sort_order, p.instance_key
                """, (rs, i) -> new Option(rs.getString(1),rs.getString(2),rs.getBoolean(4),true,
                rs.getString(3).toLowerCase(java.util.Locale.ROOT)), uid));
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
        return resolve(identity,bindUser);
    }

    @Transactional
    public User managed(SocialIdentity identity, int version, Long bindUser) {
        if (bindUser != null) {
            jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class);
            active(bindUser);
        }
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT usable AND active_version=? AND (? OR allow_binding)
                FROM social_login_provider WHERE instance_key=? FOR SHARE
                """, Boolean.class, version, bindUser == null, identity.instance()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return resolve(identity, bindUser);
    }

    private User resolve(SocialIdentity identity, Long bindUser) {
        String key = identity.instance();
        if (bindUser != null) {
            int count = jdbc.update("""
                    INSERT INTO user_rel(platform, platform_user_id, issuer, bind_user_id, last_login_at)
                    SELECT ?, ?, ?, ?, now() WHERE NOT EXISTS (
                        SELECT 1 FROM user_rel WHERE platform = ? AND bind_user_id = ? AND platform_user_id <> '0')
                    ON CONFLICT DO NOTHING
                    """, key, identity.subject(), identity.issuer(), bindUser, key, bindUser);
            if (count != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
            if (events != null) events.publishEvent(new BindingChange(bindUser,true));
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
    public void unlink(long uid, String key, String recent) {
        jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class);
        User owner = active(uid);
        if (key.equals(recent) || !configured(recent)
                || !Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM user_rel r JOIN social_login_provider p ON p.instance_key = r.platform
                     WHERE r.bind_user_id = ? AND p.usable AND r.platform = ? AND r.platform_user_id <> '0')
                    """, Boolean.class, uid, recent))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (jdbc.update("DELETE FROM user_rel WHERE bind_user_id = ? AND platform = ? AND platform_user_id <> '0'",
                uid, key) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        deletion.revokeSessionsStrict(owner.getId().toString());
        if (events != null) events.publishEvent(new BindingChange(uid,false));
        log.info("Unlinked login instance {} for user {}", key, uid);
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
