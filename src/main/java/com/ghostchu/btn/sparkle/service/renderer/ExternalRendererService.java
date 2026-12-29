package com.ghostchu.btn.sparkle.service.renderer;

import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Reusable Sparkle 3 facade for HTML/CSS/JS WebP/PNG rendering via configured external renderer nodes.
 * Any Sparkle 3 module can inject this service instead of calling renderer endpoints directly.
 */
@Service
@RequiredArgsConstructor
public class ExternalRendererService {
    private final ExternalRendererLoadBalancer loadBalancer;

    /**
     * Renders an artifact using either PROXY or DIRECT_REDIRECT depending on the selected node
     * and {@link ExternalRenderRequest#allowDirectRedirect()}.
     */
    public ExternalRenderResult render(ExternalRenderRequest request) throws RendererClientException {
        return loadBalancer.renderWithFailover(request);
    }

    /**
     * Forces raw image bytes to be returned from a renderer node (ideal for previews or inline data URIs).
     */
    public byte[] renderBytes(ExternalRenderRequest request) throws RendererClientException {
        ExternalRenderRequest proxyOnly = new ExternalRenderRequest(
                request.html(),
                request.css(),
                request.js(),
                request.width(),
                request.height(),
                request.scaleFactor(),
                request.normalizedFormat(),
                null,
                null,
                request.payload(),
                false
        );
        ExternalRenderResult result = loadBalancer.renderWithFailover(proxyOnly);
        if (result.imageBytes() == null || result.imageBytes().length == 0) {
            throw new RendererClientException(502, "Renderer returned empty image bytes");
        }
        return result.imageBytes();
    }
}
