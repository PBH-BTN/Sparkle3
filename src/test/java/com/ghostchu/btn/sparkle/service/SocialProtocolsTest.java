package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.SocialCatalog.Version;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialProtocolsTest {
    private static final String CONSUMER_TENANT = "9188040d-6c67-4c5b-b112-36a304b66dad";
    private static final String ORG_TENANT = "11111111-2222-3333-4444-555555555555";
    private static final String STATE = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    private static final String VERIFIER = "verifier-value-0123456789";

    private static class StubSocialProtocols extends SocialProtocols {
        private final Map<String, String> responses = new HashMap<>();
        private Map<String, String> lastParams;
        private String lastAuthorization;

        StubSocialProtocols(SocialCatalog catalog) {
            super(new ObjectMapper(), catalog);
        }

        void respond(String endpoint, String body) {
            responses.put(endpoint, body);
        }

        @Override
        String request(String endpoint, Map<String, String> params, boolean post, String authorization) {
            lastParams = params;
            lastAuthorization = authorization;
            String body = responses.get(endpoint);
            if (body == null) {
                throw new AssertionError("Unexpected endpoint request: " + endpoint);
            }
            return body;
        }
    }

    private SocialCatalog mockCatalog(String secret) {
        var catalog = mock(SocialCatalog.class);
        when(catalog.origin()).thenReturn("https://btn.example.org");
        when(catalog.secret(any())).thenReturn(secret);
        return catalog;
    }

    private Version microsoftVersion(String issuer) {
        return new Version("microsoft", Provider.MICROSOFT, "Microsoft", "/auth/callback/microsoft",
                1, false, false, true, Map.of(
                        "client", "ms-client-id",
                        "authorization", "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
                        "token", "https://login.microsoftonline.com/common/oauth2/v2.0/token",
                        "jwks", "https://login.microsoftonline.com/common/discovery/v2.0/keys",
                        "issuer", issuer,
                        "scope", "openid profile email",
                        "subject", "sub",
                        "auth", "post",
                        "pkce", "true"
                ));
    }

    private String signRsa(RSAKey rsa, String kid, JWTClaimsSet claims) throws Exception {
        var headerBuilder = new JWSHeader.Builder(JWSAlgorithm.RS256);
        if (kid != null) headerBuilder.keyID(kid);
        var jwt = new SignedJWT(headerBuilder.build(), claims);
        jwt.sign(new RSASSASigner(rsa));
        return jwt.serialize();
    }

    private String signEc(ECKey ec, String kid, JWTClaimsSet claims) throws Exception {
        var headerBuilder = new JWSHeader.Builder(JWSAlgorithm.ES256);
        if (kid != null) headerBuilder.keyID(kid);
        var jwt = new SignedJWT(headerBuilder.build(), claims);
        jwt.sign(new ECDSASigner(ec));
        return jwt.serialize();
    }

    private String jwksJson(JWK... keys) {
        return "{\"keys\":[" + String.join(",",
                java.util.Arrays.stream(keys).map(k -> k.toPublicJWK().toJSONString()).toList()) + "]}";
    }

    @Test
    void validatesMicrosoftIssuerModesAndNonMicrosoftExactMatch() {
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/common/v2.0",
                "https://login.microsoftonline.com/" + CONSUMER_TENANT + "/v2.0",
                CONSUMER_TENANT));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/common/v2.0/",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0/",
                ORG_TENANT));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/consumers/v2.0",
                "https://login.microsoftonline.com/" + CONSUMER_TENANT.toUpperCase() + "/v2.0",
                CONSUMER_TENANT));
        assertFalse(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/consumers/v2.0",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                ORG_TENANT));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/organizations/v2.0",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                ORG_TENANT));
        assertFalse(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/organizations/v2.0",
                "https://login.microsoftonline.com/" + CONSUMER_TENANT + "/v2.0",
                CONSUMER_TENANT));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/{tenantid}/v2.0",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                ORG_TENANT));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                null));
        assertFalse(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/common/v2.0",
                "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0",
                CONSUMER_TENANT));
        assertFalse(SocialProtocols.isValidIssuer(
                Provider.MICROSOFT,
                "https://login.microsoftonline.com/common/v2.0",
                "https://login.microsoftonline.com/common/v2.0",
                "not-a-uuid"));
        assertTrue(SocialProtocols.isValidIssuer(
                Provider.GOOGLE,
                "https://accounts.google.com/",
                "https://accounts.google.com",
                null));
        assertFalse(SocialProtocols.isValidIssuer(
                Provider.GOOGLE,
                "https://accounts.google.com",
                "https://ACCOUNTS.GOOGLE.COM",
                null));
    }

    @Test
    void exchangesMicrosoftCommonConsumersAndOrganizationsOidcTokens() throws Exception {
        RSAKey rsa = new RSAKeyGenerator(2048).keyUse(KeyUse.SIGNATURE).keyID("ms-kid").generate();
        // Omit "alg" like Microsoft's real JWKS response
        String msJwks = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"kid\":\"ms-kid\",\"x5t\":\"ms-kid\","
                + "\"n\":\"" + rsa.getModulus() + "\",\"e\":\"" + rsa.getPublicExponent()
                + "\",\"issuer\":\"https://login.microsoftonline.com/{tenantid}/v2.0\"}]}";
        var protocols = new StubSocialProtocols(mockCatalog("ms-secret"));
        protocols.respond("https://login.microsoftonline.com/common/discovery/v2.0/keys", msJwks);
        var now = Instant.now();

        // Common accepts consumer tenant
        String consumerIssuer = "https://login.microsoftonline.com/" + CONSUMER_TENANT + "/v2.0";
        String consumerToken = signRsa(rsa, "ms-kid", new JWTClaimsSet.Builder()
                .issuer(consumerIssuer)
                .subject("ms-sub-123")
                .audience("ms-client-id")
                .claim("tid", CONSUMER_TENANT)
                .claim("nonce", STATE)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://login.microsoftonline.com/common/oauth2/v2.0/token",
                "{\"id_token\":\"" + consumerToken + "\"}");
        SocialIdentity commonId = protocols.exchange(
                microsoftVersion("https://login.microsoftonline.com/common/v2.0"),
                Map.of("code", "auth-code"), STATE, VERIFIER);
        assertEquals(new SocialIdentity("microsoft", consumerIssuer, "ms-sub-123"), commonId);

        // Consumers accepts consumer tenant, rejects org tenant
        SocialIdentity consumersId = protocols.exchange(
                microsoftVersion("https://login.microsoftonline.com/consumers/v2.0"),
                Map.of("code", "auth-code"), STATE, VERIFIER);
        assertEquals(consumerIssuer, consumersId.issuer());

        String orgIssuer = "https://login.microsoftonline.com/" + ORG_TENANT + "/v2.0";
        String orgToken = signRsa(rsa, "ms-kid", new JWTClaimsSet.Builder()
                .issuer(orgIssuer)
                .subject("org-sub-456")
                .audience("ms-client-id")
                .claim("tid", ORG_TENANT)
                .claim("nonce", STATE)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://login.microsoftonline.com/common/oauth2/v2.0/token",
                "{\"id_token\":\"" + orgToken + "\"}");
        assertThrows(ResponseStatusException.class, () -> protocols.exchange(
                microsoftVersion("https://login.microsoftonline.com/consumers/v2.0"),
                Map.of("code", "auth-code"), STATE, VERIFIER));

        // Organizations accepts org tenant, rejects consumer tenant
        SocialIdentity orgId = protocols.exchange(
                microsoftVersion("https://login.microsoftonline.com/organizations/v2.0"),
                Map.of("code", "auth-code"), STATE, VERIFIER);
        assertEquals(new SocialIdentity("microsoft", orgIssuer, "org-sub-456"), orgId);

        protocols.respond("https://login.microsoftonline.com/common/oauth2/v2.0/token",
                "{\"id_token\":\"" + consumerToken + "\"}");
        assertThrows(ResponseStatusException.class, () -> protocols.exchange(
                microsoftVersion("https://login.microsoftonline.com/organizations/v2.0"),
                Map.of("code", "auth-code"), STATE, VERIFIER));
    }

    @Test
    void handlesEs256MissingIatAndSingleKeyWithoutKidAndRejectsInvalidClaims() throws Exception {
        ECKey ec = new ECKeyGenerator(Curve.P_256).keyUse(KeyUse.SIGNATURE).generate();
        var protocols = new StubSocialProtocols(mockCatalog("secret"));
        protocols.respond("https://accounts.google.com/.well-known/jwks", jwksJson(ec));
        var version = new Version("oidc", Provider.OIDC, "OIDC", "/auth/callback/oidc",
                1, false, false, true, Map.of(
                        "client", "oidc-client",
                        "authorization", "https://accounts.google.com/auth",
                        "token", "https://oauth2.googleapis.com/token",
                        "jwks", "https://accounts.google.com/.well-known/jwks",
                        "issuer", "https://accounts.google.com",
                        "scope", "openid",
                        "subject", "sub",
                        "auth", "post",
                        "pkce", "true"
                ));
        var now = Instant.now();

        // Valid ES256 without kid and without iat
        String validToken = signEc(ec, null, new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("ec-user-1")
                .audience("oidc-client")
                .claim("nonce", STATE)
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://oauth2.googleapis.com/token", "{\"id_token\":\"" + validToken + "\"}");
        assertEquals(new SocialIdentity("oidc", "https://accounts.google.com", "ec-user-1"),
                protocols.exchange(version, Map.of("code", "code"), STATE, VERIFIER));

        // Nonce mismatch
        String badNonce = signEc(ec, null, new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("ec-user-1")
                .audience("oidc-client")
                .claim("nonce", "wrong-nonce")
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://oauth2.googleapis.com/token", "{\"id_token\":\"" + badNonce + "\"}");
        assertThrows(ResponseStatusException.class,
                () -> protocols.exchange(version, Map.of("code", "code"), STATE, VERIFIER));

        // Expired beyond 60s skew
        String expired = signEc(ec, null, new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("ec-user-1")
                .audience("oidc-client")
                .claim("nonce", STATE)
                .expirationTime(Date.from(now.minusSeconds(120)))
                .build());
        protocols.respond("https://oauth2.googleapis.com/token", "{\"id_token\":\"" + expired + "\"}");
        assertThrows(ResponseStatusException.class,
                () -> protocols.exchange(version, Map.of("code", "code"), STATE, VERIFIER));

        // Audience mismatch
        String badAud = signEc(ec, null, new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("ec-user-1")
                .audience("other-client")
                .claim("nonce", STATE)
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://oauth2.googleapis.com/token", "{\"id_token\":\"" + badAud + "\"}");
        assertThrows(ResponseStatusException.class,
                () -> protocols.exchange(version, Map.of("code", "code"), STATE, VERIFIER));

        // azp mismatch
        String badAzp = signEc(ec, null, new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("ec-user-1")
                .audience(List.of("oidc-client", "second-client"))
                .claim("azp", "second-client")
                .claim("nonce", STATE)
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build());
        protocols.respond("https://oauth2.googleapis.com/token", "{\"id_token\":\"" + badAzp + "\"}");
        assertThrows(ResponseStatusException.class,
                () -> protocols.exchange(version, Map.of("code", "code"), STATE, VERIFIER));
    }

    @Test
    void exchangesOAuth2WithPostPkceAndBasicAuth() throws Exception {
        var protocols = new StubSocialProtocols(mockCatalog("s3cr3t"));
        protocols.respond("https://github.com/login/oauth/access_token", "{\"access_token\":\"tok\"}");
        protocols.respond("https://api.github.com/user", "{\"id\":42}");

        var postVersion = new Version("gh", Provider.OAUTH2, "GH", "/auth/callback/gh",
                1, false, false, true, Map.of(
                        "client", "cid",
                        "authorization", "https://github.com/login/oauth/authorize",
                        "token", "https://github.com/login/oauth/access_token",
                        "userinfo", "https://api.github.com/user",
                        "subject", "id",
                        "auth", "post",
                        "pkce", "true"
                ));
        assertEquals(new SocialIdentity("gh", null, "42"),
                protocols.exchange(postVersion, Map.of("code", "c"), STATE, VERIFIER));
        assertEquals("Bearer tok", protocols.lastAuthorization);

        var basicVersion = new Version("gh-basic", Provider.OAUTH2, "GH", "/auth/callback/gh-basic",
                1, false, false, true, Map.of(
                        "client", "cid",
                        "authorization", "https://github.com/login/oauth/authorize",
                        "token", "https://github.com/login/oauth/access_token",
                        "userinfo", "https://api.github.com/user",
                        "subject", "id",
                        "auth", "basic",
                        "pkce", "false"
                ));
        protocols.respond("https://github.com/login/oauth/access_token", "{\"access_token\":\"tok\"}");
        assertEquals(new SocialIdentity("gh-basic", null, "42"),
                protocols.exchange(basicVersion, Map.of("code", "c"), STATE, VERIFIER));
        assertFalse(protocols.lastParams.containsKey("code_verifier"));
    }

    @Test
    void discoversMicrosoftMultiTenantMetadata() {
        var protocols = new StubSocialProtocols(mockCatalog(""));
        protocols.respond(
                "https://login.microsoftonline.com/common/v2.0/.well-known/openid-configuration",
                """
                {
                  "issuer": "https://login.microsoftonline.com/{tenantid}/v2.0",
                  "authorization_endpoint": "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
                  "token_endpoint": "https://login.microsoftonline.com/common/oauth2/v2.0/token",
                  "jwks_uri": "https://login.microsoftonline.com/common/discovery/v2.0/keys"
                }
                """);
        var discovered = protocols.discover("https://login.microsoftonline.com/common/v2.0/");
        assertEquals("https://login.microsoftonline.com/common/oauth2/v2.0/authorize", discovered.get("authorization"));
        assertEquals("https://login.microsoftonline.com/common/oauth2/v2.0/token", discovered.get("token"));
        assertEquals("https://login.microsoftonline.com/common/discovery/v2.0/keys", discovered.get("jwks"));
    }
}
