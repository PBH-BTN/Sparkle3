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
import org.springframework.stereotype.Service;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.ghostchu.btn.sparkle.service.SocialCatalog.invalid;

@Service
@RequiredArgsConstructor
public class SocialProtocols {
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

    static String callback(Version v, String state) {
        return SocialCatalog.origin() + v.callback() + (openid(v) ? "?state=" + state : "");
    }

    public String redirect(Version v, String state, String verifier) throws Exception {
        var c = v.settings();
        String target = SocialCatalog.endpoint(c.get("authorization"), false).toString();
        if (openid(v)) {
            String select = "http://specs.openid.net/auth/2.0/identifier_select";
            return target + "?" + form(Map.of("openid.ns", "http://specs.openid.net/auth/2.0",
                    "openid.mode", "checkid_setup", "openid.realm", SocialCatalog.origin() + "/",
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
            String base = SocialCatalog.endpoint(issuer,false).toString().replaceFirst("/+$","");
            var metadata = json.readTree(request(base + "/.well-known/openid-configuration", Map.of(), false, null));
            if (!issuer.equals(metadata.path("issuer").asText())) throw invalid();
            var result = Map.of("authorization",metadata.required("authorization_endpoint").asText(),
                    "token",metadata.required("token_endpoint").asText(), "jwks",metadata.required("jwks_uri").asText());
            result.values().forEach(endpoint -> SocialCatalog.endpoint(endpoint,false));
            return result;
        } catch (Exception failure) { throw invalid(); }
    }

    private String request(String endpoint, Map<String,String> params, boolean post, String authorization)
            throws Exception {
        String url = SocialCatalog.endpoint(endpoint,false).toString();
        String fields = form(params);
        var connection = (HttpURLConnection) URI.create(url + (!post && !fields.isEmpty() ? "?" + fields : ""))
                .toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(7000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept","application/json");
            if (authorization != null) connection.setRequestProperty("Authorization", authorization);
            if (post) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                try (var stream = connection.getOutputStream()) {
                    stream.write(fields.getBytes(StandardCharsets.UTF_8));
                }
            }
            if (connection.getResponseCode() != 200) throw invalid();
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
        String code = response.get("code");
        if (code == null || code.isBlank() || code.length() > 8192 || response.containsKey("error")) throw invalid();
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
        if (token.has("error") || token.has("errcode")) throw invalid();
        if (v.type() == Provider.AFDIAN && token.path("ec").asInt() != 200) throw invalid();
        if (!c.getOrDefault("issuer","").isBlank()) return oidc(v,token.path("id_token").asText(),state);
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

    private SocialIdentity oidc(Version v, String raw, String state) throws Exception {
        var jwt = SignedJWT.parse(raw);
        var c = v.settings();
        var header = jwt.getHeader();
        var keys = JWKSet.parse(request(c.get("jwks"),Map.of(),false,null));
        var key = keys.getKeyByKeyId(Objects.requireNonNull(header.getKeyID()));
        if (key == null || (key.getKeyUse() != null && !KeyUse.SIGNATURE.equals(key.getKeyUse()))
                || key.getAlgorithm() != null && !key.getAlgorithm().equals(header.getAlgorithm())) throw invalid();
        boolean ok = JWSAlgorithm.RS256.equals(header.getAlgorithm()) && key instanceof RSAKey rsa
                && jwt.verify(new RSASSAVerifier(rsa))
                || JWSAlgorithm.ES256.equals(header.getAlgorithm()) && key instanceof ECKey ec
                && jwt.verify(new ECDSAVerifier(ec));
        if (!ok) throw invalid();
        var claims = jwt.getJWTClaimsSet();
        var now = Instant.now();
        String client = c.get("client");
        String issuer = claims.getIssuer();
        boolean validIssuer = c.get("issuer").equals(issuer);
        if (v.type() == Provider.MICROSOFT && "https://login.microsoftonline.com/common/v2.0".equals(c.get("issuer"))) {
            String tenant = claims.getStringClaim("tid");
            validIssuer = tenant != null && tenant.matches("[a-fA-F0-9-]{36}")
                    && ("https://login.microsoftonline.com/" + tenant + "/v2.0").equals(issuer);
        }
        if (!validIssuer || !claims.getAudience().contains(client)
                || (claims.getAudience().size() > 1 || claims.getClaim("azp") != null)
                    && !client.equals(claims.getStringClaim("azp"))
                || !state.equals(claims.getStringClaim("nonce"))
                || !claims.getExpirationTime().toInstant().isAfter(now)
                || claims.getIssueTime().toInstant().isAfter(now.plusSeconds(60))
                || claims.getNotBeforeTime() != null && claims.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(60))) {
            throw invalid();
        }
        if (claims.getSubject() == null || claims.getSubject().isBlank()) throw invalid();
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
