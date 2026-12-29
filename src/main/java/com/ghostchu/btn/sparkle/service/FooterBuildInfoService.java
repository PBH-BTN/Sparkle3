package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterBuildInfoView;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
public class FooterBuildInfoService {
    private final @Nullable FooterBuildInfoView cached;

    @Autowired
    public FooterBuildInfoService(ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this(buildPropertiesProvider.getIfAvailable());
    }

    FooterBuildInfoService(@Nullable BuildProperties buildProperties) {
        this.cached = resolve(buildProperties);
    }

    public @Nullable FooterBuildInfoView buildInfo() {
        return cached;
    }

    private static @Nullable FooterBuildInfoView resolve(@Nullable BuildProperties buildProperties) {
        if (buildProperties == null) {
            return null;
        }
        String branch = normalize(buildProperties.get("git.branch"));
        String commit = normalize(buildProperties.get("git.commit"));
        String commitShort = commit == null
                ? null
                : commit.length() > 7 ? commit.substring(0, 7) : commit;
        Instant time = buildProperties.getTime();
        OffsetDateTime builtAt = time == null ? null : OffsetDateTime.ofInstant(time, ZoneOffset.UTC);
        if (branch == null && commit == null && builtAt == null) {
            return null;
        }
        return new FooterBuildInfoView(branch, commit, commitShort, builtAt);
    }

    private static @Nullable String normalize(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "unknown".equalsIgnoreCase(trimmed)) {
            return null;
        }
        return trimmed;
    }
}
