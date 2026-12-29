package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.service.renderer.RenderCacheDirective;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class SignatureVariableRegistry {
    private static final List<SignatureVariableDefinition> DEFINITIONS = List.of(
            // User basics (CDN & browser cacheable)
            new SignatureVariableDefinition("user.nickname", SignatureVariableCategory.USER,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NICKNAME_PUBLIC, false, true, true, "SparkleUser"),
            new SignatureVariableDefinition("user.avatar", SignatureVariableCategory.USER,
                    SignatureVariableType.IMAGE, SignaturePrivacyRequirement.AVATAR_PUBLIC, false, true, true, ""),
            new SignatureVariableDefinition("user.uid", SignatureVariableCategory.USER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, true, true, "10086"),
            new SignatureVariableDefinition("user.scoreBytes", SignatureVariableCategory.USER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.POINTS_PUBLIC, false, true, true, "1099511627776"),

            // Career stats (CDN & browser cacheable)
            new SignatureVariableDefinition("career.ban", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "1284"),
            new SignatureVariableDefinition("career.banRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "42"),
            new SignatureVariableDefinition("career.feature", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "316"),
            new SignatureVariableDefinition("career.featureRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "15"),
            new SignatureVariableDefinition("career.swarm", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "9052"),
            new SignatureVariableDefinition("career.swarmRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "230"),
            new SignatureVariableDefinition("career.observation", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "48210"),
            new SignatureVariableDefinition("career.observationRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "1890"),
            new SignatureVariableDefinition("career.days", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "365"),
            new SignatureVariableDefinition("career.seeding", SignatureVariableCategory.CAREER,
                    SignatureVariableType.DURATION, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "4536000"),
            new SignatureVariableDefinition("career.downloading", SignatureVariableCategory.CAREER,
                    SignatureVariableType.DURATION, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "216000"),
            new SignatureVariableDefinition("career.sentTrafficSelfReport", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "27487790694400"),
            new SignatureVariableDefinition("career.receivedTrafficSelfReport", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "5497558138880"),
            new SignatureVariableDefinition("career.sentTrafficOtherAck", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "21990232555520"),
            new SignatureVariableDefinition("career.receivedTrafficOtherAck", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, true, true, "4398046511104"),

            // Visitor context (never CDN or browser cached)
            new SignatureVariableDefinition("visitor.ip", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "203.0.113.42"),
            new SignatureVariableDefinition("visitor.geo", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "CN, Shanghai"),
            new SignatureVariableDefinition("visitor.country", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "CN"),
            new SignatureVariableDefinition("visitor.city", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "Shanghai"),
            new SignatureVariableDefinition("visitor.isp", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "Example Telecom"),
            new SignatureVariableDefinition("visitor.asn", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "AS64496"),
            new SignatureVariableDefinition("visitor.os", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "Windows"),
            new SignatureVariableDefinition("visitor.browser", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "Chrome 135"),
            new SignatureVariableDefinition("visitor.userAgent", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "Mozilla/5.0 Chrome/135.0"),
            new SignatureVariableDefinition("visitor.proxyProvider", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, false, false, "DIRECT"),

            // Signature stats (views/clicks must not be swallowed by CDN/browser cache)
            new SignatureVariableDefinition("signature.views", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, false, false, "1520"),
            new SignatureVariableDefinition("signature.clicks", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, false, false, "87"),
            new SignatureVariableDefinition("signature.totalViews", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, false, false, "4820"),
            new SignatureVariableDefinition("signature.totalClicks", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, false, false, "314")
    );

    private final Map<String, SignatureVariableDefinition> byKey;

    public SignatureVariableRegistry() {
        Map<String, SignatureVariableDefinition> map = new LinkedHashMap<>();
        for (SignatureVariableDefinition def : DEFINITIONS) {
            map.put(def.key(), def);
        }
        this.byKey = Collections.unmodifiableMap(map);
    }

    public List<SignatureVariableDefinition> all() {
        return DEFINITIONS;
    }

    public Optional<SignatureVariableDefinition> find(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byKey.get(key.trim()));
    }

    public boolean usesVisitorVariables(Collection<String> variableKeys) {
        if (variableKeys == null || variableKeys.isEmpty()) {
            return false;
        }
        for (String key : variableKeys) {
            SignatureVariableDefinition def = byKey.get(key);
            if (def != null && def.visitorDependent()) {
                return true;
            }
        }
        return false;
    }

    public RenderCacheDirective resolveCacheDirective(Collection<String> variableKeys) {
        if (variableKeys == null || variableKeys.isEmpty()) {
            return RenderCacheDirective.PUBLIC_CDN_AND_BROWSER;
        }
        List<SignatureVariableDefinition> bound = variableKeys.stream()
                .map(byKey::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        return RenderCacheDirective.combine(bound);
    }
}
