package com.ghostchu.btn.sparkle.openapi;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiResponseCacheFilterTest {

    @Test
    void cachesJsonDocumentAndSetsCacheHeaders() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        String payload = "{\"openapi\":\"3.1.0\"}";
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_OK);
            httpRes.setContentType(MediaType.APPLICATION_JSON_VALUE);
            httpRes.getOutputStream().write(payload.getBytes(StandardCharsets.UTF_8));
        };

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), first, chain);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(first.getContentAsString()).isEqualTo(payload);
        assertThat(first.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(first.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("public, max-age=300");
        String eTag = first.getHeader(HttpHeaders.ETAG);
        assertThat(eTag).isNotBlank().startsWith("\"").endsWith("\"");

        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), second, chain);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(second.getContentAsString()).isEqualTo(payload);
        assertThat(second.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(second.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("public, max-age=300");
        assertThat(second.getHeader(HttpHeaders.ETAG)).isEqualTo(eTag);
    }

    @Test
    void returnsNotModifiedWhenIfNoneMatchMatches() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_OK);
            httpRes.setContentType(MediaType.APPLICATION_JSON_VALUE);
            httpRes.getOutputStream().write("{\"openapi\":\"3.1.0\"}".getBytes(StandardCharsets.UTF_8));
        };

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), first, chain);
        String eTag = first.getHeader(HttpHeaders.ETAG);

        MockHttpServletRequest conditional = new MockHttpServletRequest("GET", "/v3/api-docs");
        conditional.addHeader(HttpHeaders.IF_NONE_MATCH, "\"other\", W/" + eTag);
        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(conditional, second, chain);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(second.getStatus()).isEqualTo(304);
        assertThat(second.getContentAsByteArray()).isEmpty();
        assertThat(second.getHeader(HttpHeaders.ETAG)).isEqualTo(eTag);
        assertThat(second.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("public, max-age=300");

        MockHttpServletRequest wildcard = new MockHttpServletRequest("GET", "/v3/api-docs");
        wildcard.addHeader(HttpHeaders.IF_NONE_MATCH, "*");
        MockHttpServletResponse third = new MockHttpServletResponse();
        filter.doFilter(wildcard, third, chain);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(third.getStatus()).isEqualTo(304);
        assertThat(third.getContentAsByteArray()).isEmpty();
    }

    @Test
    void cachesYamlIndependentlyFromJson() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletRequestWrapperHolder holder = new HttpServletRequestWrapperHolder(
                    ((MockHttpServletRequest) req).getRequestURI()
            );
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_OK);
            if (holder.uri().endsWith(".yaml")) {
                httpRes.setContentType("application/vnd.oai.openapi");
                httpRes.getOutputStream().write("openapi: '3.1.0'".getBytes(StandardCharsets.UTF_8));
            } else {
                httpRes.setContentType(MediaType.APPLICATION_JSON_VALUE);
                httpRes.getOutputStream().write("{\"openapi\":\"3.1.0\"}".getBytes(StandardCharsets.UTF_8));
            }
        };

        MockHttpServletResponse jsonFirst = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), jsonFirst, chain);
        MockHttpServletResponse yamlFirst = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs.yaml"), yamlFirst, chain);
        MockHttpServletResponse jsonSecond = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), jsonSecond, chain);
        MockHttpServletResponse yamlSecond = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs.yaml"), yamlSecond, chain);

        assertThat(calls.get()).isEqualTo(2);
        assertThat(jsonSecond.getContentAsString()).isEqualTo("{\"openapi\":\"3.1.0\"}");
        assertThat(yamlSecond.getContentAsString()).isEqualTo("openapi: '3.1.0'");
        assertThat(jsonSecond.getHeader(HttpHeaders.ETAG)).isNotEqualTo(yamlSecond.getHeader(HttpHeaders.ETAG));
    }

    @Test
    void servesHeadFromWarmCacheWithoutBody() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        byte[] payload = "{\"openapi\":\"3.1.0\"}".getBytes(StandardCharsets.UTF_8);
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_OK);
            httpRes.setContentType(MediaType.APPLICATION_JSON_VALUE);
            httpRes.getOutputStream().write(payload);
        };

        MockHttpServletResponse warm = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), warm, chain);

        MockHttpServletResponse head = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("HEAD", "/v3/api-docs"), head, chain);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(head.getStatus()).isEqualTo(200);
        assertThat(head.getContentLength()).isEqualTo(payload.length);
        assertThat(head.getHeader(HttpHeaders.ETAG)).isEqualTo(warm.getHeader(HttpHeaders.ETAG));
        assertThat(head.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("public, max-age=300");
        assertThat(head.getContentAsByteArray()).isEmpty();
    }

    @Test
    void doesNotCacheErrorResponses() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            httpRes.getOutputStream().write("error".getBytes(StandardCharsets.UTF_8));
        };

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), first, chain);
        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/v3/api-docs"), second, chain);

        assertThat(calls.get()).isEqualTo(2);
        assertThat(first.getStatus()).isEqualTo(500);
        assertThat(first.getHeader(HttpHeaders.ETAG)).isNull();
        assertThat(second.getStatus()).isEqualTo(500);
    }

    @Test
    void bypassesUnrelatedPathsAndQueryStrings() throws Exception {
        OpenApiResponseCacheFilter filter = new OpenApiResponseCacheFilter();
        AtomicInteger calls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            calls.incrementAndGet();
            HttpServletResponse httpRes = (HttpServletResponse) res;
            httpRes.setStatus(HttpServletResponse.SC_OK);
            httpRes.getOutputStream().write("ok".getBytes(StandardCharsets.UTF_8));
        };

        filter.doFilter(new MockHttpServletRequest("GET", "/api/ui/session"), new MockHttpServletResponse(), chain);
        filter.doFilter(new MockHttpServletRequest("GET", "/api/ui/session"), new MockHttpServletResponse(), chain);

        MockHttpServletRequest withQuery1 = new MockHttpServletRequest("GET", "/v3/api-docs");
        withQuery1.setQueryString("group=public");
        filter.doFilter(withQuery1, new MockHttpServletResponse(), chain);

        MockHttpServletRequest withQuery2 = new MockHttpServletRequest("GET", "/v3/api-docs");
        withQuery2.setQueryString("group=public");
        filter.doFilter(withQuery2, new MockHttpServletResponse(), chain);

        assertThat(calls.get()).isEqualTo(4);
    }

    private record HttpServletRequestWrapperHolder(String uri) {
    }
}
