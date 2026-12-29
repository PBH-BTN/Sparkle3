package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.util.AntPathMatcher;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public final class AdminPolicy {
    public static final String ADMIN_AUTHORITY = "admin";
    public static final String ROLE_ADMIN_AUTHORITY = "ROLE_ADMIN";
    public static final String MODERATOR_AUTHORITY = "moderator";
    public static final String ROLE_MODERATOR_AUTHORITY = "ROLE_MODERATOR";

    private static final AntPathMatcher PATHS = new AntPathMatcher();
    private static final Set<String> MODERATOR_PAGES = Set.of(
            "/admin", "/admin/dashboard", "/admin/rules", "/admin/ban-ranking", "/admin/ip-tags",
            "/admin/geoip-permissive", "/admin/modules", "/admin/ban-submissions", "/admin/heartbeat-lookup",
            "/admin/userapps", "/admin/users", "/admin/ip-query-comments", "/admin/moderation-queue",
            "/admin/comment-policy", "/admin/content-moderation", "/admin/ai-moderation",
            "/admin/btn/client-features", "/admin/tasks"
    );
    private static final String[] MODERATOR_MODULES = {
            "/api/admin/dashboard", "/api/admin/rules", "/api/admin/ban-ranking", "/api/ui/ban-ladder",
            "/api/admin/ip-tags", "/api/admin/geoip-permissive", "/api/admin/geoip-city-blacklist",
            "/api/admin/modules", "/api/admin/ban-submissions", "/api/admin/heartbeat-lookup",
            "/api/admin/userapps", "/api/admin/ip-query-comments", "/api/admin/ai-moderation",
            "/api/admin/content-moderation", "/api/admin/client-features", "/api/admin/client-discovery"
    };
    private AdminPolicy() {
    }

    public static boolean isAdmin(User user) {
        return user != null
                && !user.isSuspended()
                && user.roleNames().contains(ADMIN_AUTHORITY);
    }

    public static boolean isModerator(User user) {
        return user != null
                && !user.isSuspended()
                && user.roleNames().contains(MODERATOR_AUTHORITY);
    }

    /**
     * Administrators inherit every moderator capability.
     */
    public static boolean hasModeratorAccess(User user) {
        return isAdmin(user) || isModerator(user);
    }

    public static Collection<GrantedAuthority> authorities(User user) {
        Set<String> authorities = new LinkedHashSet<>();
        authorities.add("ROLE_USER");
        authorities.add("user");
        if (user != null && !user.isSuspended()) {
            for (String role : user.roleNames()) {
                authorities.add(role);
                authorities.add("ROLE_" + role.toUpperCase(Locale.ROOT));
            }
            if (isAdmin(user)) {
                authorities.add(MODERATOR_AUTHORITY);
                authorities.add(ROLE_MODERATOR_AUTHORITY);
            }
        }
        return authorities.stream()
                .<GrantedAuthority>map(SimpleGrantedAuthority::new)
                .toList();
    }

    public static boolean canAccessModeratorModule(String method, String path) {
        if (path == null) {
            return false;
        }
        boolean read = "GET".equals(method) || "HEAD".equals(method);
        if (read && MODERATOR_PAGES.contains(path)) {
            return true;
        }
        for (String module : MODERATOR_MODULES) {
            if (modulePath(path, module)) {
                return true;
            }
        }
        if (read && "/api/admin/tasks".equals(path)) {
            return true;
        }
        if (read && "/api/admin/pending-badges".equals(path)) {
            return true;
        }
        if (read && "/api/admin/btn/editors".equals(path)) {
            return true;
        }
        if (read && "/api/admin/users/moderation".equals(path)) {
            return true;
        }
        if (read && "/api/admin/abuseipdb/metadata".equals(path)) {
            return true;
        }
        if (read && "/api/admin/abuseipdb/templates".equals(path)) {
            return true;
        }
        if ("POST".equals(method) && "/api/admin/abuseipdb/templates/preview".equals(path)) {
            return true;
        }
        if ("POST".equals(method) && "/api/admin/abuseipdb/reports/single".equals(path)) {
            return true;
        }
        return "POST".equals(method) && PATHS.match("/api/admin/users/moderation/{id}/ban", path);
    }
    private static boolean modulePath(String path, String module) {
        return path.equals(module) || path.startsWith(module + "/");
    }

}
