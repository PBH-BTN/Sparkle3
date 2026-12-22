package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SwarmVisibility {
    private final UserMapper users;

    public boolean currentViewer() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof SparkleUserDetails viewer
                && allowsPrivate(viewer.getUserId());
    }

    public boolean applicationViewer(Userapp app) {
        return app != null && !app.isSuspended() && allowsPrivate(app.getOwner());
    }

    public boolean allowsPrivate(Long userId) {
        return userId != null && AdminPolicy.hasModeratorAccess(users.selectById(userId));
    }
}
