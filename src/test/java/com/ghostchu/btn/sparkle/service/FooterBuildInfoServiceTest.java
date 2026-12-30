package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterBuildInfoView;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class FooterBuildInfoServiceTest {
    @Test
    void resolvesBranchCommitShortCommitAndUtcBuildTime() {
        Properties props = new Properties();
        props.setProperty("git.branch", "master");
        props.setProperty("git.commit", "b4e0db30a86487ea975432950bb33469d8f84a0e");
        props.setProperty("time", "2026-12-29T12:14:50Z");

        FooterBuildInfoService service = new FooterBuildInfoService(new BuildProperties(props));
        FooterBuildInfoView info = service.buildInfo();

        assertNotNull(info);
        assertEquals("master", info.branch());
        assertEquals("b4e0db30a86487ea975432950bb33469d8f84a0e", info.commit());
        assertEquals("b4e0db3", info.commitShort());
        assertEquals(OffsetDateTime.of(2026, 12, 29, 12, 14, 50, 0, ZoneOffset.UTC), info.builtAt());
    }

    @Test
    void returnsNullWhenBuildPropertiesAreMissing() {
        FooterBuildInfoService service = new FooterBuildInfoService((BuildProperties) null);
        assertNull(service.buildInfo());
    }

    @Test
    void treatsUnknownAndBlankGitValuesAsNullWhileKeepingBuildTime() {
        Properties props = new Properties();
        props.setProperty("git.branch", "unknown");
        props.setProperty("git.commit", "   ");
        props.setProperty("time", "2026-12-29T12:14:50Z");

        FooterBuildInfoService service = new FooterBuildInfoService(new BuildProperties(props));
        FooterBuildInfoView info = service.buildInfo();

        assertNotNull(info);
        assertNull(info.branch());
        assertNull(info.commit());
        assertNull(info.commitShort());
        assertEquals(OffsetDateTime.of(2026, 12, 29, 12, 14, 50, 0, ZoneOffset.UTC), info.builtAt());
    }
}
