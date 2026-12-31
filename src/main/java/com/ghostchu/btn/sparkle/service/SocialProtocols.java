package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.SocialCatalog.Version;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.ghostchu.btn.sparkle.service.SocialCatalog.invalid;

@Service
@RequiredArgsConstructor
@Slf4j
public class SocialProtocols {
    private static final String MICROSOFT_CONSUMER_TENANT_ID = "9188040d-6c67-4c5b-b112-36a304b66dad";
    private static final Pattern MICROSOFT_MULTI_TENANT_ISSUER = Pattern.compile(
            "^https://login\\.microsoftonline\\.com/(common|consumers|organizations|\\{tenantid\\})/v2\\.0$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UUID_PATTERN = Pattern.compile("[a-fA-F0-9-]{36}");
    private final ObjectMapper json;
    private final SocialCatalog catalog;

    public static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private static String form(Map<String,String> fields) {
        return fields.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    private static boolean openid(Version v) {
        return v.type() == Provider.STEAM || v.type() == Provider.OPENID2;
    }

    private static String stripTrailingSlashes(String value) {
        return value == null ? "" : value.replaceFirst("/+$", "");
    }

    private static String sanitize(String value) {
        if (value == null || value.isBlank()) return "unknown";
        String cleaned = value.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        return cleaned.length() > 128 ? cleaned.substring(0, 128) : cleaned;
    }

    static boolean isValidIssuer(Provider type, String configuredIssuer, String tokenIssuer, String tenantId) {
        String normalizedConfigured = stripTrailingSlashes(configuredIssuer);
        String normalizedToken = stripTrailingSlashes(tokenIssuer);
        if (normalizedConfigured.isEmpty() || normalizedToken.isEmpty()) return false;
        if (type == Provider.MICROSOFT) {
            Matcher matcher = MICROSOFT_MULTI_TENANT_ISSUER.matcher(normalizedConfigured);
            if (matcher.matches()) {
                if (tenantId == null || !UUID_PATTERN.matcher(tenantId).matches()) return false;
                String mode = matcher.group(1).toLowerCase(Locale.ROOT);
                if ("consumers".equals(mode) && !MICROSOFT_CONSUMER_TENANT_ID.equalsIgnoreCase(tenantId)) return false;
                if ("organizations".equals(mode) && MICROSOFT_CONSUMER_TENANT_ID.equalsIgnoreCase(tenantId)) return false;
                return ("https://login.microsoftonline.com/" + tenantId + "/v2.0").equalsIgnoreCase(normalizedToken);
            }
            return normalizedConfigured.equalsIgnoreCase(normalizedToken);
        }
        return normalizedConfigured.equals(normalizedToken);
    }

    private static boolean isValidDiscoveryIssuer(String requestedIssuer, String metadataIssuer) {
        String normalizedRequested = stripTrailingSlashes(requestedIssuer);
        String normalizedMetadata = stripTrailingSlashes(metadataIssuer);
        if (normalizedRequested.isEmpty() || normalizedMetadata.isEmpty()) return false;
        if (normalizedRequested.equals(normalizedMetadata)) return true;
        Matcher requested = MICROSOFT_MULTI_TENANT_ISSUER.matcher(normalizedRequested);
        return requested.matches()
                && "https://login.microsoftonline.com/{tenantid}/v2.0".equalsIgnoreCase(normalizedMetadata);
    }

    private String callback(Version v, String state) {
        return catalog.origin() + v.callback() + (openid(v) ? "?state=" + state : "");
    }

    public String redirect(Version v, String state, String verifier) throws Exception {
        var c = v.settings();
        String target = SocialCatalog.endpoint(c.get("authorization"), false).toString();
        if (openid(v)) {
            String select = "http://specs.openid.net/auth/2.0/identifier_select";
            return target + "?" + form(Map.of("openid.ns", "http://specs.openid.net/auth/2.0",
                    "openid.mode", "checkid_setup", "openid.realm", catalog.origin() + "/",
                    "openid.return_to", callback(v,state), "openid.identity", select, "openid.claimed_id", select));
        }
        var params = new HashMap<>(Map.of("response_type","code","state",state,
                "redirect_uri",callback(v,state),"scope",c.getOrDefault("scope",""),
                v.type() == Provider.WECHAT ? "appid" : "client_id", c.get("client")));
        if (!c.getOrDefault("issuer","").isBlank()) params.put("nonce",state);
        if (!"false".equals(c.get("pkce"))) {
            params.put("code_challenge_method","S256");
            params.put("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))));
        }
        return target + "?" + form(params) + (v.type() == Provider.WECHAT ? "#wechat_redirect" : "");
    }

    public Map<String,String> discover(String issuer) {
        try {
            String base = stripTrailingSlashes(SocialCatalog.endpoint(issuer,false).toString());
            var metadata = json.readTree(request(base + "/.well-known/openid-configuration", Map.of(), false, null));
            String metadataIssuer = metadata.path("issuer").asText();
            if (!isValidDiscoveryIssuer(issuer, metadataIssuer)) {
                log.warn("OIDC discovery issuer mismatch for host {}", URI.create(base).getHost());
                throw invalid();
            }
            var result = Map.of("authorization",metadata.required("authorization_endpoint").asText(),
                    "token",metadata.required("token_endpoint").asText(), "jwks",metadata.required("jwks_uri").asText());
            result.values().forEach(endpoint -> SocialCatalog.endpoint(endpoint,false));
            return result;
        } catch (Exception failure) { throw invalid(); }
    }

    private String extractSafeError(byte[] body) {
        if (body == null || body.length == 0) return "none";
        try {
            var node = json.readTree(body);
            if (!node.isObject()) return "non_object";
            var parts = new ArrayList<String>();
            if (node.hasNonNull("error")) parts.add(sanitize(node.get("error").asText()));
            if (node.has("error_codes") && node.get("error_codes").isArray()) {
                var codes = new ArrayList<String>();
                node.get("error_codes").forEach(c -> {
                    if (c.isIntegralNumber() || c.isTextual()) codes.add(sanitize(c.asText()));
                });
                if (!codes.isEmpty()) parts.add("codes=" + String.join(",", codes));
            }
            if (node.hasNonNull("errcode")) parts.add("errcode=" + sanitize(node.get("errcode").asText()));
            if (node.hasNonNull("ec")) parts.add("ec=" + sanitize(node.get("ec").asText()));
            return parts.isEmpty() ? "unspecified" : String.join(" ", parts);
        } catch (Exception ignored) {
            return "unparseable";
        }
    }

    String request(String endpoint, Map<String,String> params, boolean post, String authorization)
            throws Exception {
        String url = SocialCatalog.endpoint(endpoint,false).toString();
        String fields = form(params);
        var connection = (HttpURLConnection) URI.create(url + (!post && !fields.isEmpty() ? "?" + fields : ""))
                .toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept","application/json");
            connection.setRequestProperty("User-Agent","Sparkle3/1.0");
            if (authorization != null) connection.setRequestProperty("Authorization", authorization);
            if (post) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                try (var stream = connection.getOutputStream()) {
                    stream.write(fields.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status != 200) {
                byte[] errorBody = null;
                try (var errorStream = connection.getErrorStream()) {
                    if (errorStream != null) errorBody = errorStream.readNBytes(4096);
                } catch (Exception ignored) {
                }
                log.warn("Social protocol HTTP {} from {} (error={})",
                        status, URI.create(url).getHost(), extractSafeError(errorBody));
                throw invalid();
            }
            try (var stream = connection.getInputStream()) {
                byte[] content = stream.readNBytes(524289);
                if (content.length > 524288) throw invalid();
                return new String(content, StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    public SocialIdentity exchange(Version v, Map<String,String> response, String state, String verifier)
            throws Exception {
        var c = v.settings();
        if (openid(v)) return openidIdentity(v, response, state);
        if (response.containsKey("error")) {
            log.warn("Social callback returned error={} for provider {}", sanitize(response.get("error")), v.key());
            throw invalid();
        }
        String code = response.get("code");
        if (code == null || code.isBlank() || code.length() > 8192) {
            log.warn("Social callback missing or invalid authorization code for provider {}", v.key());
            throw invalid();
        }
        String secret = catalog.secret(v);
        var params = new HashMap<>(Map.of("grant_type","authorization_code","code",code,
                "client_id",c.get("client"),"redirect_uri",callback(v,state)));
        String header = null;
        if (!"false".equals(c.get("pkce"))) params.put("code_verifier",verifier);
        if ("basic".equals(c.get("auth"))) {
            header = "Basic " + Base64.getEncoder().encodeToString(
                    (encode(c.get("client")) + ":" + encode(secret)).getBytes(StandardCharsets.UTF_8));
            params.remove("client_id");
        } else if (!secret.isBlank()) params.put("client_secret",secret);
        if (v.type() == Provider.WECHAT) {
            params = new HashMap<>(Map.of("appid", c.get("client"), "secret",secret,"code",code,
                    "grant_type","authorization_code"));
        }
        if (v.type() == Provider.QQ) params.put("fmt","json");
        JsonNode token = json.readTree(request(c.get("token"),params,v.type() != Provider.WECHAT,header));
        if (token.has("error") || token.has("errcode")) {
            String err = token.has("error") ? sanitize(token.path("error").asText())
                    : "errcode=" + sanitize(token.path("errcode").asText());
            log.warn("Social token endpoint returned error={} for provider {}", err, v.key());
            throw invalid();
        }
        if (v.type() == Provider.AFDIAN && token.path("ec").asInt() != 200) {
            log.warn("Social token endpoint returned ec={} for provider {}", token.path("ec").asInt(), v.key());
            throw invalid();
        }
        if (!c.getOrDefault("issuer","").isBlank()) {
            String idToken = token.path("id_token").asText("");
            if (idToken.isBlank()) {
                log.warn("Social token response missing id_token for provider {}", v.key());
                throw invalid();
            }
            return oidc(v, idToken, state);
        }
        if (v.type() == Provider.QQ) {
            token = json.readTree(request(c.get("userinfo"),Map.of("access_token",token.required("access_token").asText(),
                    "fmt","json"),false,null));
            if (!c.get("client").equals(token.path("client_id").asText())) throw invalid();
        } else if (!c.getOrDefault("userinfo","").isBlank()) {
            token = json.readTree(request(c.get("userinfo"),Map.of(),false,
                    "Bearer " + token.required("access_token").asText()));
        }
        return new SocialIdentity(v.key(), null, subject(token, c.get("subject")));
    }

    private String subject(JsonNode token, String path) {
        JsonNode subject = token;
        for (String part : path.split("\\.")) {
            subject = subject.isArray() ? subject.path(Integer.parseInt(part)) : subject.path(part);
        }
        if (!subject.isTextual() && !subject.isIntegralNumber()) throw invalid();
        return subject.asText();
    }

    private JWK selectKey(JWKSet keys, String kid) {
        if (kid != null) return keys.getKeyByKeyId(kid);
        var signatureKeys = keys.getKeys().stream()
                .filter(k -> k.getKeyUse() == null || KeyUse.SIGNATURE.equals(k.getKeyUse()))
                .toList();
        return signatureKeys.size() == 1 ? signatureKeys.getFirst() : null;
    }

    private boolean verifySignature(SignedJWT jwt, JWK key, JWSAlgorithm algorithm) throws Exception {
        if (key instanceof RSAKey rsa && (JWSAlgorithm.RS256.equals(algorithm)
                || JWSAlgorithm.RS384.equals(algorithm) || JWSAlgorithm.RS512.equals(algorithm))) {
            return jwt.verify(new RSASSAVerifier(rsa));
        }
        if (key instanceof ECKey ec && (JWSAlgorithm.ES256.equals(algorithm)
                || JWSAlgorithm.ES384.equals(algorithm) || JWSAlgorithm.ES512.equals(algorithm))) {
            return jwt.verify(new ECDSAVerifier(ec));
        }
        return false;
    }

    private SocialIdentity oidc(Version v, String raw, String state) throws Exception {
        var jwt = SignedJWT.parse(raw);
        var c = v.settings();
        var header = jwt.getHeader();
        var algorithm = header.getAlgorithm();
        var keys = JWKSet.parse(request(c.get("jwks"),Map.of(),false,null));
        var key = selectKey(keys, header.getKeyID());
        if (key == null || (key.getKeyUse() != null && !KeyUse.SIGNATURE.equals(key.getKeyUse()))
                || key.getAlgorithm() != null && !key.getAlgorithm().equals(algorithm)) {
            log.warn("OIDC validation failed (jwks_key_missing) for provider {}", v.key());
            throw invalid();
        }
        if (!verifySignature(jwt, key, algorithm)) {
            log.warn("OIDC validation failed (signature_invalid) for provider {}", v.key());
            throw invalid();
        }
        var claims = jwt.getJWTClaimsSet();
        var now = Instant.now();
        String client = c.get("client");
        String issuer = claims.getIssuer();
        if (!isValidIssuer(v.type(), c.get("issuer"), issuer, claims.getStringClaim("tid"))) {
            log.warn("OIDC validation failed (issuer_mismatch) for provider {}", v.key());
            throw invalid();
        }
        var audience = claims.getAudience();
        if (audience == null || !audience.contains(client)
                || (audience.size() > 1 || claims.getClaim("azp") != null)
                && !client.equals(claims.getStringClaim("azp"))) {
            log.warn("OIDC validation failed (audience_mismatch) for provider {}", v.key());
            throw invalid();
        }
        if (!state.equals(claims.getStringClaim("nonce"))) {
            log.warn("OIDC validation failed (nonce_mismatch) for provider {}", v.key());
            throw invalid();
        }
        if (claims.getExpirationTime() == null
                || !claims.getExpirationTime().toInstant().isAfter(now.minusSeconds(60))) {
            log.warn("OIDC validation failed (token_expired) for provider {}", v.key());
            throw invalid();
        }
        if (claims.getIssueTime() != null && claims.getIssueTime().toInstant().isAfter(now.plusSeconds(60))) {
            log.warn("OIDC validation failed (token_not_yet_issued) for provider {}", v.key());
            throw invalid();
        }
        if (claims.getNotBeforeTime() != null && claims.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(60))) {
            log.warn("OIDC validation failed (token_not_yet_valid) for provider {}", v.key());
            throw invalid();
        }
        if (claims.getSubject() == null || claims.getSubject().isBlank()) {
            log.warn("OIDC validation failed (subject_missing) for provider {}", v.key());
            throw invalid();
        }
        String id = v.type() == Provider.OIDC
                ? subject(json.readTree(jwt.getPayload().toString()), c.get("subject")) : claims.getSubject();
        return new SocialIdentity(v.key(), issuer, id);
    }

    private SocialIdentity openidIdentity(Version v, Map<String,String> response, String state) throws Exception {
        var c = v.settings();
        String claimed = response.get("openid.claimed_id");
        String prefix = c.get("prefix");
        if (!"http://specs.openid.net/auth/2.0".equals(response.get("openid.ns"))
                || !"id_res".equals(response.get("openid.mode"))
                || !callback(v,state).equals(response.get("openid.return_to"))
                || !c.get("authorization").equals(response.get("openid.op_endpoint"))
                || prefix == null || !prefix.startsWith("https://") || !claimed.startsWith(prefix)
                || !claimed.equals(response.get("openid.identity"))
                || !Arrays.asList(response.get("openid.signed").split(",")).containsAll(List.of(
                "op_endpoint","return_to","response_nonce","assoc_handle","claimed_id","identity"))) throw invalid();
        Instant when = Instant.parse(response.get("openid.response_nonce").substring(0,20));
        if (Math.abs(when.getEpochSecond() - Instant.now().getEpochSecond()) > 300) throw invalid();
        var fields = new HashMap<String,String>();
        response.forEach((k,val) -> { if (k.startsWith("openid.")) fields.put(k,val); });
        fields.put("openid.mode","check_authentication");
        String check = request(c.get("authorization"),fields,true,null);
        if (check.lines().noneMatch("is_valid:true"::equals)) throw invalid();
        String id = claimed.substring(prefix.length());
        if (v.type() == Provider.STEAM && !id.matches("[0-9]{17}")) throw invalid();
        return new SocialIdentity(v.key(), null, id);
    }
}
