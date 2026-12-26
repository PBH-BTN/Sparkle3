package com.ghostchu.btn.sparkle.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class SocialCatalog {
    public record Draft(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Provider protocol or preset") Provider type,
            @Schema(description = "Button label") String name,
            @Schema(description = "Unique local callback path") String callback,
            @Schema(description = "Protocol endpoints, field mappings and options without credentials") Map<String,String> settings,
            @Schema(description = "Write-only client secret or directory bind password") String secret) {
        @Override public String toString() { return "Draft[" + key + "]"; }
    }
    public record Version(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Provider protocol or preset") Provider type,
            @Schema(description = "Button label") String name,
            @Schema(description = "Unique local callback path") String callback,
            @Schema(description = "Configuration revision number") int version,
            @Schema(description = "Published version") boolean active,
            @Schema(description = "Administrator completed a test sign-in") boolean verified,
            @Schema(description = "Credential stored") boolean configured,
            @Schema(description = "Protocol endpoints, field mappings and options without credentials") Map<String,String> settings) {}
    public record Impact(
            @Schema(description = "Number of linked identities") long bound,
            @Schema(description = "Users without another enabled identity") long stranded) {}
    private static final Set<String> FIELDS = Set.of("client", "authorization", "token", "userinfo", "issuer",
            "jwks", "subject", "scope", "auth", "base", "filter", "bind", "group", "registration",
            "nickname", "email", "avatar", "domain", "prefix", "attribute", "pkce", "source", "uid");
    private static final Set<String> TRUSTED = Set.of("github.com","api.github.com","accounts.google.com",
            "www.googleapis.com","openidconnect.googleapis.com","oauth2.googleapis.com","login.microsoftonline.com",
            "graph.microsoft.com","oauth.telegram.org","discord.com","www.facebook.com","graph.facebook.com",
            "x.com","api.x.com","steamcommunity.com","open.weixin.qq.com","api.weixin.qq.com","graph.qq.com",
            "afdian.net","afdian.com","ifdian.net");
    private final JdbcTemplate jdbc;
    private final ClientRegistrationRepository clients;
    private final ObjectMapper json;

    public SocialCatalog(JdbcTemplate jdbc, ClientRegistrationRepository clients, ObjectMapper json) {
        this.jdbc = jdbc;
        this.clients = clients;
        this.json = json;
    }

    public static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
    static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }

    public String origin() {
        String value = jdbc.queryForObject("SELECT callback_origin FROM social_login_policy WHERE singleton", String.class);
        if (value == null) value = System.getenv("SPARKLE_SOCIAL_ORIGIN");
        if (value == null || value.isBlank()) throw conflict();
        return normalizeOrigin(value);
    }

    private static String normalizeOrigin(String value) {
        if (value == null || value.length() > 300) throw invalid();
        URI uri;
        try { uri = URI.create(value.strip()); } catch (IllegalArgumentException bad) { throw invalid(); }
        int port = uri.getPort();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getRawAuthority().endsWith(":") || port == 0 || port > 65535
                || uri.getQuery() != null || uri.getFragment() != null
                || !Set.of("", "/").contains(uri.getRawPath())) throw invalid();
        return "https://" + uri.getHost().toLowerCase(Locale.ROOT)
                + (port == -1 || port == 443 ? "" : ":" + port);
    }

    @Transactional
    public String saveOrigin(String value) {
        String origin = normalizeOrigin(value);
        lock();
        jdbc.update("UPDATE social_login_policy SET callback_origin = ? WHERE singleton", origin);
        return origin;
    }

    static URI endpoint(String value, boolean ldap) {
        URI uri;
        try { uri = URI.create(value); } catch (RuntimeException bad) { throw invalid(); }
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null || uri.getFragment() != null || uri.getQuery() != null
                || (ldap ? !Set.of("ldap","ldaps").contains(uri.getScheme()) : !"https".equals(uri.getScheme()))) {
            throw invalid();
        }
        String allowed = System.getenv().getOrDefault("SPARKLE_SOCIAL_ALLOWED_ORIGINS", "");
        if (!(!ldap && TRUSTED.contains(host) && uri.getPort() == -1)
                && Arrays.stream(allowed.split(",")).map(String::strip).noneMatch(
                        (uri.getScheme() + "://" + uri.getRawAuthority())::equals)) throw invalid();
        return uri;
    }

    private byte[] decryptLegacy(String key, int version, byte[] data) {
        try {
            byte[] master = Base64.getDecoder().decode(System.getenv("SPARKLE_SOCIAL_MASTER_KEY"));
            if (master.length != 32) throw conflict();
            byte[] nonce = new byte[12];
            var buffer = ByteBuffer.wrap(data);
            buffer.get(nonce);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(master, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD((key + ":" + version).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(data, buffer.position(), buffer.remaining());
        } catch (Exception failure) { throw conflict(); }
    }

    public String secret(Version v) {
        if (!v.configured()) return "";
        return jdbc.queryForObject("""
                SELECT c.client_secret, c.encrypted_credentials FROM social_login_provider_config c JOIN social_login_provider p
                ON c.provider_id = p.id WHERE p.instance_key = ? AND c.version = ?
                """, (rs, row) -> rs.getString(1) != null ? rs.getString(1)
                : new String(decryptLegacy(v.key(), v.version(), rs.getBytes(2)), StandardCharsets.UTF_8),
                v.key(), v.version());
    }

    private Map<String,String> read(String value) {
        try { return json.readValue(value, new TypeReference<>() {}); }
        catch (Exception e) { throw conflict(); }
    }

    public List<Version> versions(String key) {
        return jdbc.query("""
                SELECT p.instance_key, p.provider_type, p.display_name, p.callback_path, c.version,
                       c.version = p.active_version, c.verified_at IS NOT NULL,
                       (c.client_secret IS NOT NULL OR c.encrypted_credentials IS NOT NULL), c.settings::text
                FROM social_login_provider p JOIN social_login_provider_config c ON p.id = c.provider_id
                WHERE p.archived_at IS NULL AND c.settings->>'source' = 'managed'
                  AND (?::text IS NULL OR p.instance_key = ?)
                ORDER BY p.instance_key, c.version DESC LIMIT 1000
                """, (rs, i) -> new Version(rs.getString(1), Provider.valueOf(rs.getString(2)),
                rs.getString(3), rs.getString(4), rs.getInt(5), rs.getBoolean(6), rs.getBoolean(7),
                rs.getBoolean(8), read(rs.getString(9))), key, key);
    }

    public Version version(String key, int version) {
        return versions(key).stream().filter(v -> version == 0 ? v.active() : v.version() == version)
                .findFirst().orElseThrow(SocialCatalog::conflict);
    }

    public Impact impact(String key) {
        return jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE NOT EXISTS (
                  SELECT 1 FROM user_rel other JOIN social_login_provider p ON other.platform=p.instance_key
                  WHERE other.bind_user_id=r.bind_user_id AND other.platform <> r.platform
                    AND other.platform_user_id <> '0' AND p.usable))
                FROM user_rel r WHERE r.platform = ? AND r.platform_user_id <> '0'
                """, (rs,i) -> new Impact(rs.getLong(1),rs.getLong(2)),key);
    }

    private void lock() { jdbc.queryForObject("SELECT singleton FROM social_login_policy FOR UPDATE", Boolean.class); }

    @Transactional
    public int save(Draft d) {
        if (d.key() == null || !d.key().matches("[a-z][a-z0-9_-]{0,63}") || d.type() == null
                || clients.findByRegistrationId(d.key()) != null || d.key().equals("github")
                || d.callback() == null || !d.callback().matches("/auth/callback/[a-zA-Z0-9_-]{1,100}")
                || d.name() == null || d.name().isBlank() || d.name().length() > 100 || d.settings() == null
                || !FIELDS.containsAll(d.settings().keySet()) || d.settings().values().stream()
                .anyMatch(x -> x == null || x.length() > 2048 || x.chars().anyMatch(Character::isISOControl))) throw invalid();
        origin();
        var map = new HashMap<>(d.settings());
        map.put("source", "managed");
        boolean ldap = d.type() == Provider.LDAP;
        endpoint(map.get("authorization"), ldap);
        if (Set.of(Provider.FLARUM, Provider.OIDC, Provider.MICROSOFT, Provider.GOOGLE, Provider.TELEGRAM).contains(d.type())
                && (map.getOrDefault("issuer","").isBlank() || map.getOrDefault("jwks","").isBlank()
                || !Arrays.asList(map.getOrDefault("scope","").split(" ")).contains("openid")
                || d.type() != Provider.OIDC && !"sub".equals(map.get("subject")))) throw invalid();
        if (ldap && (!map.getOrDefault("filter","").contains("{0}") || map.getOrDefault("base","").isBlank())) {
            throw invalid();
        }
        if (Set.of(Provider.STEAM,Provider.OPENID2).contains(d.type())
                && !map.getOrDefault("prefix","").startsWith("https://")) throw invalid();
        if (d.secret() != null && d.secret().length() > 8192) throw invalid();
        if (!ldap && d.type() != Provider.STEAM && d.type() != Provider.OPENID2) {
            endpoint(map.get("token"), false);
            if (map.getOrDefault("client","").isBlank()) throw invalid();
        }
        for (String field : List.of("userinfo","jwks","issuer")) {
            if (!map.getOrDefault(field,"").isBlank()) endpoint(map.get(field), false);
        }
        if (map.getOrDefault("subject","").isBlank()) throw invalid();
        lock();
        var old = versions(d.key());
        if (old.isEmpty() && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM social_login_provider WHERE instance_key=? OR callback_path=?)
                    OR EXISTS(SELECT 1 FROM user_rel WHERE platform=?)
                """, Boolean.class, d.key(), d.callback(), d.key()))) throw conflict();
        if (!old.isEmpty()) {
            var prev = old.getFirst();
            if (prev.type() != d.type() || !prev.callback().equals(d.callback())) throw conflict();
            for (String field : List.of("authorization","issuer","client","subject","base","userinfo","token","jwks","prefix")) {
                if (!Objects.equals(prev.settings().get(field), map.get(field))) throw conflict();
            }
        }
        int next = old.isEmpty() ? 1 : old.getFirst().version() + 1;
        String secret = d.secret();
        if ((secret == null || secret.isBlank()) && !old.isEmpty()) secret = secret(old.getFirst());
        if (secret != null && secret.isBlank()) secret = null;
        if (old.isEmpty()) jdbc.update("""
                INSERT INTO social_login_provider(instance_key,provider_type,display_name,callback_path)
                VALUES (?,?,?,?)
                """, d.key(), d.type().name(), d.name().strip(), d.callback());
        String encoded;
        try { encoded = json.writeValueAsString(map); } catch (Exception failure) { throw invalid(); }
        jdbc.update("""
                INSERT INTO social_login_provider_config(provider_id,version,settings,client_secret)
                SELECT id,?,?::jsonb,? FROM social_login_provider WHERE instance_key=? AND archived_at IS NULL
                """, next, encoded, secret, d.key());
        return next;
    }

    @Transactional
    public void verified(Version v) {
        lock();
        jdbc.update("""
                UPDATE social_login_provider_config c SET verified_at=now() FROM social_login_provider p
                WHERE p.id=c.provider_id AND p.instance_key=? AND c.version=? AND p.archived_at IS NULL
                """,v.key(),v.version());
    }

    @Transactional
    public void publish(String key, int number) {
        lock();
        Version v = version(key,number);
        if (!v.verified() || number <= 0) throw conflict();
        secret(v);
        if (jdbc.update("""
                UPDATE social_login_provider SET active_version=?, allow_registration=?
                WHERE instance_key=? AND archived_at IS NULL AND NOT enabled
                """, v.version(), Boolean.parseBoolean(v.settings().get("registration")), key) != 1) throw conflict();
    }

    @Transactional
    public void archive(String key) {
        lock();
        if (versions(key).isEmpty() || impact(key).bound() > 0 || jdbc.update("""
                UPDATE social_login_provider SET archived_at=now() WHERE instance_key=? AND NOT enabled
                """,key) != 1) throw conflict();
    }
}
