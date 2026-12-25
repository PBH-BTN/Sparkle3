package com.ghostchu.btn.sparkle.service.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminPendingBadgeModels.PendingBadgesResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminPendingBadgeService {
    private final List<AdminPendingBadgeProvider> providers;

    public PendingBadgesResponse getBadges(boolean isAdmin) {
        Map<String, Long> badges = new LinkedHashMap<>();
        Map<String, Long> pages = new LinkedHashMap<>();
        for (AdminPendingBadgeProvider provider : providers) {
            if (!isAdmin && !provider.moderatorVisible()) {
                continue;
            }
            long count = safeCount(provider);
            if (count <= 0) {
                continue;
            }
            badges.put(provider.key(), count);
            pages.merge(provider.pageId(), count, Long::sum);
        }
        return new PendingBadgesResponse(Map.copyOf(badges), Map.copyOf(pages));
    }

    private long safeCount(AdminPendingBadgeProvider provider) {
        try {
            return Math.max(0L, provider.count());
        } catch (Exception exception) {
            log.warn("Unable to compute admin pending badge {}: {}", provider.key(), exception.getMessage());
            return 0L;
        }
    }
}
