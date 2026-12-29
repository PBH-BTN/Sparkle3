package com.ghostchu.btn.sparkle.service.renderer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderCacheDirectiveTest {
    @Test
    void combinesMostRestrictivePolicy() {
        var publicOnly = RenderCacheDirective.combine(List.of(
                RenderCacheDirective.PUBLIC_CDN_AND_BROWSER,
                RenderCacheDirective.PUBLIC_CDN_AND_BROWSER
        ));
        assertTrue(publicOnly.allowCdnCache());
        assertTrue(publicOnly.allowBrowserCache());

        var mixedBrowserOnly = RenderCacheDirective.combine(List.of(
                RenderCacheDirective.PUBLIC_CDN_AND_BROWSER,
                RenderCacheDirective.BROWSER_ONLY
        ));
        assertFalse(mixedBrowserOnly.allowCdnCache());
        assertTrue(mixedBrowserOnly.allowBrowserCache());

        var mixedNoCache = RenderCacheDirective.combine(List.of(
                RenderCacheDirective.PUBLIC_CDN_AND_BROWSER,
                RenderCacheDirective.NO_CACHE
        ));
        assertFalse(mixedNoCache.allowCdnCache());
        assertFalse(mixedNoCache.allowBrowserCache());
    }

    @Test
    void mapsAllFourModesToSpringCacheControlHeaders() {
        assertEquals("max-age=3600, public",
                RenderCacheDirective.PUBLIC_CDN_AND_BROWSER.toSpringCacheControl(3600).getHeaderValue());
        assertEquals("max-age=3600, private",
                RenderCacheDirective.BROWSER_ONLY.toSpringCacheControl(3600).getHeaderValue());
        assertEquals("max-age=0, must-revalidate, public, s-maxage=3600",
                RenderCacheDirective.CDN_ONLY.toSpringCacheControl(3600).getHeaderValue());
        assertEquals("no-store, must-revalidate, private",
                RenderCacheDirective.NO_CACHE.toSpringCacheControl(3600).getHeaderValue());
    }
}
