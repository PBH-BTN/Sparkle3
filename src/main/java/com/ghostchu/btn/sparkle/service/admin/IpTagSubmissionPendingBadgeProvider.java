package com.ghostchu.btn.sparkle.service.admin;

import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IpTagSubmissionPendingBadgeProvider implements AdminPendingBadgeProvider {
    public static final String KEY = "ip-tags:submissions";
    public static final String PAGE_ID = "ip-tags";

    private final IpTagMapper ipTagMapper;

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String pageId() {
        return PAGE_ID;
    }

    @Override
    public boolean moderatorVisible() {
        return true;
    }

    @Override
    public long count() {
        return Math.max(0L, ipTagMapper.countSubmissions("PENDING"));
    }
}
