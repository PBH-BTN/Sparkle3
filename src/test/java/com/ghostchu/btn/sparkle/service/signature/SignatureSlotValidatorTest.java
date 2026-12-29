package com.ghostchu.btn.sparkle.service.signature;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.AvatarVisibility;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.constants.PointsVisibility;
import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignatureSlotValidatorTest {
    private final SignatureVariableRegistry registry = new SignatureVariableRegistry();
    private final SignatureSlotValidator validator = new SignatureSlotValidator(registry, new ObjectMapper());

    private final List<SignatureSlotSchema> slots = List.of(
            new SignatureSlotSchema("title", "Title", "", List.of(SignatureVariableType.TEXT), true,
                    "user.nickname", new SignatureSlotLayout(0, 0, 50, 20)),
            new SignatureSlotSchema("metric", "Metric", "",
                    List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES), false,
                    "career.ban", new SignatureSlotLayout(0, 25, 50, 20))
    );

    @Test
    void acceptsValidBindingsAndRejectsTypeMismatch() throws Exception {
        Map<String, String> ok = validator.validateAndNormalizeBindings(slots, Map.of(
                "title", "user.nickname",
                "metric", "career.sentTrafficOtherAck"
        ));
        assertEquals("user.nickname", ok.get("title"));
        assertEquals("career.sentTrafficOtherAck", ok.get("metric"));

        BusinessException mismatch = assertThrows(BusinessException.class, () ->
                validator.validateAndNormalizeBindings(slots, Map.of(
                        "title", "user.nickname",
                        "metric", "visitor.ip"
                )));
        assertEquals(HttpStatus.BAD_REQUEST, mismatch.getStatusCode());

        BusinessException missingRequired = assertThrows(BusinessException.class, () ->
                validator.validateAndNormalizeBindings(slots, Map.of(
                        "metric", "career.ban"
                )));
        assertEquals(HttpStatus.BAD_REQUEST, missingRequired.getStatusCode());
    }

    @Test
    void detectsPrivacyWarningsWhenSettingsClosedOrBlurred() {
        User user = new User()
                .setId(42L)
                .setNickname("Alice")
                .setNicknameModerationStatus("APPROVED")
                .setAvatarModerationStatus("PENDING");
        UserPrivacySettings privacy = new UserPrivacySettings(
                42L,
                AvatarVisibility.BLURRED,
                UsernameVisibility.BLURRED,
                PointsVisibility.HIDDEN,
                true,
                LifetimeTrafficVisibility.HIDDEN
        );

        List<SignaturePrivacyWarning> warnings = validator.detectPrivacyWarnings(Map.of(
                "title", "user.nickname",
                "avatar", "user.avatar",
                "points", "user.scoreBytes",
                "bans", "career.ban",
                "views", "signature.views"
        ), user, privacy);

        assertEquals(4, warnings.size());
        assertTrue(warnings.stream().anyMatch(w -> "NICKNAME_BLURRED".equals(w.reasonCode())));
        assertTrue(warnings.stream().anyMatch(w -> "AVATAR_NOT_APPROVED".equals(w.reasonCode())));
        assertTrue(warnings.stream().anyMatch(w -> "POINTS_HIDDEN".equals(w.reasonCode())));
        assertTrue(warnings.stream().anyMatch(w -> "CAREER_HIDDEN".equals(w.reasonCode())));
    }
}
