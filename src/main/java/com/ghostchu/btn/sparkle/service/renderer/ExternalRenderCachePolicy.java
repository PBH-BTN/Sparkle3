package com.ghostchu.btn.sparkle.service.renderer;

/**
 * Declares whether output produced from a module, variable, or template may be cached
 * by shared CDNs/proxies and/or end-user browsers.
 */
public interface ExternalRenderCachePolicy {
    boolean allowCdnCache();

    boolean allowBrowserCache();
}
