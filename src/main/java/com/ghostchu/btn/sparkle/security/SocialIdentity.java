package com.ghostchu.btn.sparkle.security;

import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.math.BigInteger;
import java.util.Map;

/** Extract a stable identifier only after the corresponding protocol has authenticated the response. */
public record SocialIdentity(String instance, String issuer, String subject) implements java.io.Serializable {
    public enum Provider {
        GITHUB, MICROSOFT, GOOGLE, DISCORD, STEAM, WECHAT, QQ, AFDIAN, FLARUM,
        X, FACEBOOK, TELEGRAM, OAUTH2, OIDC, OPENID2, LDAP
    }

    public SocialIdentity {
        if (instance == null || !instance.matches("[a-z][a-z0-9_-]{0,63}")
                || subject == null || subject.isBlank() || subject.length() > 255
                || subject.equals("0") || subject.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Invalid external identity");
        }
    }

    public static SocialIdentity authenticated(Provider type, String instance, OAuth2User user, String field) {
        return switch (type) {
            case MICROSOFT, GOOGLE, FLARUM, TELEGRAM, OIDC -> {
                if (!(user instanceof OidcUser oidc) || oidc.getIdToken().getIssuer() == null) {
                    throw new IllegalArgumentException("Missing OIDC issuer");
                }
                var token = oidc.getIdToken();
                yield new SocialIdentity(instance, token.getIssuer().toString(), token.getSubject());
            }
            case GITHUB, DISCORD, FACEBOOK -> mapped(instance, user.getAttributes(), "id");
            case X -> mapped(instance, user.getAttributes(), "data.id");
            case WECHAT, QQ -> mapped(instance, user.getAttributes(), "openid");
            case AFDIAN -> mapped(instance, user.getAttributes(), "user_id");
            case OAUTH2 -> mapped(instance, user.getAttributes(), field);
            default -> throw new IllegalArgumentException("Unsupported OAuth protocol");
        };
    }

    static SocialIdentity mapped(String instance, Map<String, Object> attributes, String path) {
        if (path == null || path.isBlank() || path.length() > 255) throw new IllegalArgumentException();
        Object current = attributes;
        for (String key : path.split("\\.", -1)) {
            if (key.isBlank() || !(current instanceof Map<?, ?> map)) throw new IllegalArgumentException();
            current = map.get(key);
        }
        String id = switch (current) {
            case String value -> value;
            case Integer value -> value.toString();
            case Long value -> value.toString();
            case BigInteger value -> value.toString();
            case null, default -> throw new IllegalArgumentException("Invalid identity field");
        };
        return new SocialIdentity(instance, null, id);
    }
}
