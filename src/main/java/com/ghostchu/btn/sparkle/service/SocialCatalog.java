package com.ghostchu.btn.sparkle.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.mapper.SocialLoginMapper;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import org.springframework.http.HttpStatus;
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
    private final SocialLoginMapper socialLoginMapper;
    private final ClientRegistrationRepository clients;
    private final ObjectMapper json;

    public SocialCatalog(SocialLoginMapper socialLoginMapper, ClientRegistrationRepository clients, ObjectMapper json) {
        this.socialLoginMapper = socialLoginMapper;
        this.clients = clients;
        this.json = json;
    }

    public static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
    static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }

    public String origin() {
        String value = socialLoginMapper.selectCallbackOrigin();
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
        socialLoginMapper.updateCallbackOrigin(origin);
        return origin;
    }

    static URI endpoint(String value, boolean ldap) {
        URI uri;
        try { uri = URI.create(value); } catch (RuntimeException bad) { throw invalid(); }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (scheme == null || host == null || uri.getUserInfo() != null || uri.getFragment() != null || uri.getQuery() != null
                || (ldap ? !Set.of("ldap","ldaps").contains(scheme) : !"https".equals(scheme))) {
            throw invalid();
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        String authority = port == -1 ? lowerHost : lowerHost + ":" + port;
        String normalizedOrigin = scheme + "://" + authority;
        String allowed = System.getenv().getOrDefault("SPARKLE_SOCIAL_ALLOWED_ORIGINS", "");
        if (!(!ldap && TRUSTED.contains(lowerHost) && port == -1)
                && Arrays.stream(allowed.split(",")).map(String::strip)
                .map(entry -> entry.toLowerCase(Locale.ROOT))
                .noneMatch(normalizedOrigin::equals)) throw invalid();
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
        var row = socialLoginMapper.selectProviderSecret(v.key(), v.version());
        if (row == null) throw conflict();
        return row.clientSecret() != null ? row.clientSecret()
                : new String(decryptLegacy(v.key(), v.version(), row.encryptedCredentials()), StandardCharsets.UTF_8);
    }

    private Map<String,String> read(String value) {
        try { return json.readValue(value, new TypeReference<>() {}); }
        catch (Exception e) { throw conflict(); }
    }

    public List<Version> versions(String key) {
        return socialLoginMapper.listCatalogVersions(key).stream()
                .map(row -> new Version(row.instanceKey(), Provider.valueOf(row.providerType()),
                        row.displayName(), row.callbackPath(), row.version(), row.active(), row.verified(),
                        row.configured(), read(row.settingsJson())))
                .toList();
    }

    public Version version(String key, int version) {
        return versions(key).stream().filter(v -> version == 0 ? v.active() : v.version() == version)
                .findFirst().orElseThrow(SocialCatalog::conflict);
    }

    public Impact impact(String key) {
        var row = socialLoginMapper.selectProviderImpact(key);
        return new Impact(row.bound(), row.stranded());
    }

    private void lock() { socialLoginMapper.lockPolicyForUpdate(); }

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
        if (old.isEmpty() && socialLoginMapper.existsProviderOrPlatformConflict(d.key(), d.callback())) {
            throw conflict();
        }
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
        if (old.isEmpty()) {
            socialLoginMapper.insertManagedProvider(d.key(), d.type().name(), d.name().strip(), d.callback());
        }
        String encoded;
        try { encoded = json.writeValueAsString(map); } catch (Exception failure) { throw invalid(); }
        socialLoginMapper.insertManagedProviderConfig(d.key(), next, encoded, secret);
        return next;
    }

    @Transactional
    public void verified(Version v) {
        lock();
        socialLoginMapper.markConfigVerified(v.key(), v.version());
    }

    @Transactional
    public void publish(String key, int number) {
        lock();
        Version v = version(key,number);
        if (!v.verified() || number <= 0) throw conflict();
        secret(v);
        if (socialLoginMapper.publishProviderVersion(
                key, v.version(), Boolean.parseBoolean(v.settings().get("registration"))) != 1) {
            throw conflict();
        }
    }

    @Transactional
    public void archive(String key) {
        lock();
        if (versions(key).isEmpty() || impact(key).bound() > 0 || socialLoginMapper.archiveProvider(key) != 1) {
            throw conflict();
        }
    }
}
