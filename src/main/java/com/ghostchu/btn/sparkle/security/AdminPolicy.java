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
            "/admin", "/admin/tasks", "/admin/announcements", "/admin/userapps", "/admin/github-sync",
            "/admin/btn", "/admin/modules", "/admin/rules", "/admin/messages", "/admin/users",
            "/admin/ip-query-comments", "/admin/moderation-queue", "/admin/ban-submissions"
    );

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
        if (read && (MODERATOR_PAGES.contains(path) || PATHS.match("/admin/btn/*", path))) {
            return true;
        }
        if ("/api/admin/client-features".equals(path)) {
            return read || "PUT".equals(method);
        }
        if (modulePath(path, "/api/admin/notices") || modulePath(path, "/api/admin/btn")
                || modulePath(path, "/api/admin/rules") || path.equals("/api/admin/messages")) {
            return true;
        }
        if (read) {
            return switch (path) {
                case "/api/admin/ip-tags", "/api/admin/tasks", "/api/admin/modules", "/api/admin/github-sync", "/api/admin/userapps",
                     "/api/admin/users/moderation", "/api/admin/ai-moderation/queue", "/api/admin/ban-submissions",
                     "/api/admin/ban-submissions/ranking", "/api/admin/ip-query-comments" -> true;
                default -> PATHS.match("/api/admin/ip-query-comments/{id}", path);
            };
        }
        return switch (method) {
            case "POST" -> path.equals("/api/admin/ip-tags")
                    || PATHS.match("/api/admin/ip-tags/{id:[0-9]+}/members", path)
                    || path.equals("/api/admin/ban-ranking/rules")
                    || path.equals("/api/admin/ban-ranking/rules/coverage")
                    || PATHS.match("/api/admin/ban-ranking/rules/{id:[0-9]+}", path)
                    || path.equals("/api/admin/github-sync/run")
                    || PATHS.match("/api/admin/github-sync/targets/{id}/run", path)
                    || PATHS.match("/api/admin/userapps/{id}/ban", path)
                    || PATHS.match("/api/admin/users/moderation/{id}/ban", path)
                    || PATHS.match("/api/admin/ip-query-comments/{id}/restore", path)
                    || PATHS.match("/api/admin/ip-query-comments/{id}/reaudit", path);
            case "PUT" -> PATHS.match("/api/admin/modules/{id}", path)
                    || PATHS.match("/api/admin/ip-query-comments/{id}", path);
            case "DELETE" -> path.equals("/api/admin/client-discovery/unknown")
                    || PATHS.match("/api/admin/ip-query-comments/{id}", path);
            default -> false;
        };
    }

    private static boolean modulePath(String path, String module) {
        return path.equals(module) || path.startsWith(module + "/");
    }

}
