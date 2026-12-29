package com.ghostchu.btn.sparkle.service.signature;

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
            // User basics
            new SignatureVariableDefinition("user.nickname", SignatureVariableCategory.USER,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NICKNAME_PUBLIC, false, "SparkleUser"),
            new SignatureVariableDefinition("user.avatar", SignatureVariableCategory.USER,
                    SignatureVariableType.IMAGE, SignaturePrivacyRequirement.AVATAR_PUBLIC, false, ""),
            new SignatureVariableDefinition("user.uid", SignatureVariableCategory.USER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, "10086"),
            new SignatureVariableDefinition("user.scoreBytes", SignatureVariableCategory.USER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.POINTS_PUBLIC, false, "1099511627776"),

            // Career stats
            new SignatureVariableDefinition("career.ban", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "1284"),
            new SignatureVariableDefinition("career.banRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "42"),
            new SignatureVariableDefinition("career.feature", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "316"),
            new SignatureVariableDefinition("career.featureRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "15"),
            new SignatureVariableDefinition("career.swarm", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "9052"),
            new SignatureVariableDefinition("career.swarmRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "230"),
            new SignatureVariableDefinition("career.observation", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "48210"),
            new SignatureVariableDefinition("career.observationRecent", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "1890"),
            new SignatureVariableDefinition("career.days", SignatureVariableCategory.CAREER,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "365"),
            new SignatureVariableDefinition("career.seeding", SignatureVariableCategory.CAREER,
                    SignatureVariableType.DURATION, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "4536000"),
            new SignatureVariableDefinition("career.downloading", SignatureVariableCategory.CAREER,
                    SignatureVariableType.DURATION, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "216000"),
            new SignatureVariableDefinition("career.sentTrafficSelfReport", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "27487790694400"),
            new SignatureVariableDefinition("career.receivedTrafficSelfReport", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "5497558138880"),
            new SignatureVariableDefinition("career.sentTrafficOtherAck", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "21990232555520"),
            new SignatureVariableDefinition("career.receivedTrafficOtherAck", SignatureVariableCategory.CAREER,
                    SignatureVariableType.BYTES, SignaturePrivacyRequirement.CAREER_PUBLIC, false, "4398046511104"),

            // Visitor context (never cached across visitors)
            new SignatureVariableDefinition("visitor.ip", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "203.0.113.42"),
            new SignatureVariableDefinition("visitor.geo", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "CN, Shanghai"),
            new SignatureVariableDefinition("visitor.country", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "CN"),
            new SignatureVariableDefinition("visitor.city", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "Shanghai"),
            new SignatureVariableDefinition("visitor.isp", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "Example Telecom"),
            new SignatureVariableDefinition("visitor.asn", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "AS64496"),
            new SignatureVariableDefinition("visitor.os", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "Windows"),
            new SignatureVariableDefinition("visitor.browser", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "Chrome 135"),
            new SignatureVariableDefinition("visitor.userAgent", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "Mozilla/5.0 Chrome/135.0"),
            new SignatureVariableDefinition("visitor.proxyProvider", SignatureVariableCategory.VISITOR,
                    SignatureVariableType.TEXT, SignaturePrivacyRequirement.NONE, true, "DIRECT"),

            // Signature stats (per-card and aggregated across all cards of the user)
            new SignatureVariableDefinition("signature.views", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, "1520"),
            new SignatureVariableDefinition("signature.clicks", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, "87"),
            new SignatureVariableDefinition("signature.totalViews", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, "4820"),
            new SignatureVariableDefinition("signature.totalClicks", SignatureVariableCategory.SIGNATURE_STATS,
                    SignatureVariableType.NUMBER, SignaturePrivacyRequirement.NONE, false, "314")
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
}
