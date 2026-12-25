package com.ghostchu.btn.sparkle.service.admin;

/**
 * Provides a pending todo count badge for an admin navigation item or in-page tab.
 * Implementations are auto-discovered by {@link AdminPendingBadgeService}.
 */
public interface AdminPendingBadgeProvider {
    /**
     * Unique badge identifier, e.g. {@code "ip-tags:submissions"}.
     */
    String key();

    /**
     * Admin navigation page ID matching {@code frontend/src/router/adminNavigation.ts}, e.g. {@code "ip-tags"}.
     */
    String pageId();

    /**
     * Whether moderators (non-admin staff) are allowed to view this badge count.
     */
    boolean moderatorVisible();

    /**
     * Current pending item count (non-negative).
     */
    long count();
}
