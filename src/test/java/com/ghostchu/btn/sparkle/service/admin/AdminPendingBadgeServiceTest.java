package com.ghostchu.btn.sparkle.service.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminPendingBadgeModels.PendingBadgesResponse;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPendingBadgeServiceTest {
    @Test
    void filtersAdminOnlyProvidersForModeratorsAndAggregatesByPage() {
        AdminPendingBadgeProvider moderatorProvider = provider("ip-tags:submissions", "ip-tags", true, 4);
        AdminPendingBadgeProvider secondSamePage = provider("ip-tags:other", "ip-tags", true, 2);
        AdminPendingBadgeProvider adminOnlyProvider = provider("exports:pending", "exports", false, 7);
        AdminPendingBadgeProvider zeroProvider = provider("comments:pending", "ip-query-comments", true, 0);
        AdminPendingBadgeProvider failingProvider = new AdminPendingBadgeProvider() {
            @Override
            public String key() {
                return "broken:item";
            }

            @Override
            public String pageId() {
                return "broken";
            }

            @Override
            public boolean moderatorVisible() {
                return true;
            }

            @Override
            public long count() {
                throw new IllegalStateException("boom");
            }
        };

        var service = new AdminPendingBadgeService(List.of(
                moderatorProvider, secondSamePage, adminOnlyProvider, zeroProvider, failingProvider
        ));

        PendingBadgesResponse adminResult = service.getBadges(true);
        assertEquals(Map.of(
                "ip-tags:submissions", 4L,
                "ip-tags:other", 2L,
                "exports:pending", 7L
        ), adminResult.badges());
        assertEquals(Map.of(
                "ip-tags", 6L,
                "exports", 7L
        ), adminResult.pages());

        PendingBadgesResponse moderatorResult = service.getBadges(false);
        assertEquals(Map.of(
                "ip-tags:submissions", 4L,
                "ip-tags:other", 2L
        ), moderatorResult.badges());
        assertEquals(Map.of("ip-tags", 6L), moderatorResult.pages());
    }

    @Test
    void moderatorCanReadPendingBadgesEndpointOnly() {
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/pending-badges"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/pending-badges"));
    }

    private static AdminPendingBadgeProvider provider(String key, String pageId, boolean moderatorVisible, long count) {
        return new AdminPendingBadgeProvider() {
            @Override
            public String key() {
                return key;
            }

            @Override
            public String pageId() {
                return pageId;
            }

            @Override
            public boolean moderatorVisible() {
                return moderatorVisible;
            }

            @Override
            public long count() {
                return count;
            }
        };
    }
}
