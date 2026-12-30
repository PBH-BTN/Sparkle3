package com.ghostchu.btn.sparkle.openapi;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

class OpenApiResponseCacheFilter extends OncePerRequestFilter {
    static final String CACHE_CONTROL = "public, max-age=300";
    private static final Set<String> CACHEABLE_PATHS = Set.of("/v3/api-docs", "/v3/api-docs.yaml");

    private final ConcurrentHashMap<String, CachedDocument> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            filterChain.doFilter(request, response);
            return;
        }
        if (request.getQueryString() != null) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = normalizePath(request);
        if (!CACHEABLE_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        CachedDocument cached = cache.get(path);
        if (cached != null) {
            writeCachedResponse(request, response, cached);
            return;
        }

        if ("HEAD".equals(method)) {
            filterChain.doFilter(request, response);
            return;
        }

        Object lock = locks.computeIfAbsent(path, ignored -> new Object());
        synchronized (lock) {
            cached = cache.get(path);
            if (cached != null) {
                writeCachedResponse(request, response, cached);
                return;
            }

            ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
            filterChain.doFilter(request, wrapper);
            if (wrapper.getStatus() == HttpServletResponse.SC_OK) {
                byte[] body = wrapper.getContentAsByteArray();
                if (body.length > 0) {
                    CachedDocument created = new CachedDocument(body, wrapper.getContentType(), computeETag(body));
                    cache.put(path, created);
                    wrapper.setHeader(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL);
                    wrapper.setHeader(HttpHeaders.ETAG, created.eTag());
                    if (matchesIfNoneMatch(request.getHeader(HttpHeaders.IF_NONE_MATCH), created.eTag())) {
                        wrapper.resetBuffer();
                        wrapper.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
                        return;
                    }
                    wrapper.copyBodyToResponse();
                    return;
                }
            }
            wrapper.copyBodyToResponse();
        }
    }

    private static String normalizePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private static void writeCachedResponse(
            HttpServletRequest request,
            HttpServletResponse response,
            CachedDocument cached
    ) throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL);
        response.setHeader(HttpHeaders.ETAG, cached.eTag());
        if (matchesIfNoneMatch(request.getHeader(HttpHeaders.IF_NONE_MATCH), cached.eTag())) {
            response.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
        if (cached.contentType() != null) {
            response.setContentType(cached.contentType());
        }
        response.setContentLength(cached.body().length);
        if ("GET".equals(request.getMethod())) {
            response.getOutputStream().write(cached.body());
        }
    }

    private static boolean matchesIfNoneMatch(String headerValue, String eTag) {
        if (headerValue == null || headerValue.isBlank()) {
            return false;
        }
        for (String rawCandidate : headerValue.split(",")) {
            String candidate = rawCandidate.trim();
            if ("*".equals(candidate)) {
                return true;
            }
            if (candidate.startsWith("W/")) {
                candidate = candidate.substring(2);
            }
            if (eTag.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static String computeETag(byte[] body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
            return "\"" + HexFormat.of().formatHex(digest) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest is unavailable", e);
        }
    }

    private record CachedDocument(byte[] body, String contentType, String eTag) {
    }
}
