package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.constants.AvatarVisibility;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.constants.PointsVisibility;
import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.LifetimeTraffic;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserRelMapper;
import com.ghostchu.btn.sparkle.service.BlurredAvatarDiskCache;
import com.ghostchu.btn.sparkle.service.FooterVisitorService;
import com.ghostchu.btn.sparkle.service.UserCareerService;
import com.ghostchu.btn.sparkle.service.UserCareerService.CareerView;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.UserPublicProfileService;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignatureVariableResolverTest {
    @Test
    void hidesProtectedValuesAndResolvesAllowedValues() throws Exception {
        SignatureVariableRegistry registry = new SignatureVariableRegistry();
        UserPublicProfileService profiles = mock(UserPublicProfileService.class);
        UserCareerService careerService = mock(UserCareerService.class);
        FooterVisitorService visitorService = mock(FooterVisitorService.class);
        IPDBManager ipdb = mock(IPDBManager.class);
        BlurredAvatarDiskCache avatarCache = mock(BlurredAvatarDiskCache.class);
        UserRelMapper relMapper = mock(UserRelMapper.class);

        SignatureVariableResolver resolver = new SignatureVariableResolver(
                registry, profiles, careerService, visitorService, ipdb, avatarCache, relMapper);

        User user = new User()
                .setId(100L)
                .setNickname("GhostChu")
                .setScoreBytes(2048L)
                .setNicknameModerationStatus("APPROVED")
                .setAvatarModerationStatus("APPROVED");

        UserPrivacySettings hiddenPrivacy = new UserPrivacySettings(
                100L, AvatarVisibility.HIDDEN, UsernameVisibility.BLURRED,
                PointsVisibility.HIDDEN, true, LifetimeTrafficVisibility.HIDDEN);
        when(profiles.publicNickname(user)).thenReturn("Gho****u");

        var stats = new SignatureVariableResolver.CardStatsSnapshot(12, 3, 120, 30);
        var hiddenResolved = resolver.resolveSlots(user, hiddenPrivacy, Map.of(
                "nick", "user.nickname",
                "points", "user.scoreBytes",
                "bans", "career.ban",
                "views", "signature.views",
                "totalViews", "signature.totalViews"
        ), stats, null, false);

        assertEquals("Gho****u", hiddenResolved.get("nick").displayValue());
        assertTrue(hiddenResolved.get("nick").hiddenByPrivacy());
        assertEquals("--", hiddenResolved.get("points").displayValue());
        assertTrue(hiddenResolved.get("points").hiddenByPrivacy());
        assertEquals("--", hiddenResolved.get("bans").displayValue());
        assertTrue(hiddenResolved.get("bans").hiddenByPrivacy());
        assertEquals("12", hiddenResolved.get("views").rawValue());
        assertEquals("120", hiddenResolved.get("totalViews").rawValue());

        UserPrivacySettings openPrivacy = new UserPrivacySettings(
                100L, AvatarVisibility.ORIGINAL, UsernameVisibility.FULL,
                PointsVisibility.SHOW, true, LifetimeTrafficVisibility.SHOW);
        when(profiles.publicNickname(user)).thenReturn("GhostChu");
        when(careerService.read(100L, 100L)).thenReturn(new CareerView(
                Map.of("ban", "999", "seeding", "90000"),
                new LifetimeTraffic("1024", "2048", "4096", "8192",
                        OffsetDateTime.now(), false, OffsetDateTime.now())
        ));

        var openResolved = resolver.resolveSlots(user, openPrivacy, Map.of(
                "nick", "user.nickname",
                "points", "user.scoreBytes",
                "bans", "career.ban",
                "seeding", "career.seeding",
                "ackUp", "career.sentTrafficOtherAck"
        ), stats, null, false);

        assertEquals("GhostChu", openResolved.get("nick").displayValue());
        assertFalse(openResolved.get("points").hiddenByPrivacy());
        assertEquals("2048", openResolved.get("points").rawValue());
        assertEquals("999", openResolved.get("bans").rawValue());
        assertEquals("1d 1h", openResolved.get("seeding").displayValue());
        assertEquals("4096", openResolved.get("ackUp").rawValue());
    }
}
