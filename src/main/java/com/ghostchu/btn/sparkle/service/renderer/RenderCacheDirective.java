package com.ghostchu.btn.sparkle.service.renderer;

import org.springframework.http.CacheControl;

import java.util.Collection;
import java.util.concurrent.TimeUnit;

/**
 * Immutable CDN and browser cache policy directive used by external renderer callers.
 * When multiple policies are combined, the most restrictive rule wins.
 */
public record RenderCacheDirective(
        boolean allowCdnCache,
        boolean allowBrowserCache
) implements ExternalRenderCachePolicy {
    public static final RenderCacheDirective PUBLIC_CDN_AND_BROWSER = new RenderCacheDirective(true, true);
    public static final RenderCacheDirective BROWSER_ONLY = new RenderCacheDirective(false, true);
    public static final RenderCacheDirective CDN_ONLY = new RenderCacheDirective(true, false);
    public static final RenderCacheDirective NO_CACHE = new RenderCacheDirective(false, false);

    public static RenderCacheDirective combine(Collection<? extends ExternalRenderCachePolicy> policies) {
        if (policies == null || policies.isEmpty()) {
            return PUBLIC_CDN_AND_BROWSER;
        }
        boolean cdn = true;
        boolean browser = true;
        for (ExternalRenderCachePolicy policy : policies) {
            if (policy == null) continue;
            if (!policy.allowCdnCache()) cdn = false;
            if (!policy.allowBrowserCache()) browser = false;
            if (!cdn && !browser) {
                return NO_CACHE;
            }
        }
        return new RenderCacheDirective(cdn, browser);
    }

    public CacheControl toSpringCacheControl(int maxAgeSeconds) {
        if (maxAgeSeconds <= 0 || (!allowCdnCache && !allowBrowserCache)) {
            return CacheControl.noStore().cachePrivate().mustRevalidate();
        }
        if (allowCdnCache && allowBrowserCache) {
            return CacheControl.maxAge(maxAgeSeconds, TimeUnit.SECONDS).cachePublic();
        }
        if (!allowCdnCache) {
            return CacheControl.maxAge(maxAgeSeconds, TimeUnit.SECONDS).cachePrivate();
        }
        // CDN-only: browser must revalidate, shared caches may serve for maxAgeSeconds.
        return CacheControl.maxAge(0, TimeUnit.SECONDS)
                .sMaxAge(maxAgeSeconds, TimeUnit.SECONDS)
                .cachePublic()
                .mustRevalidate();
    }
}
