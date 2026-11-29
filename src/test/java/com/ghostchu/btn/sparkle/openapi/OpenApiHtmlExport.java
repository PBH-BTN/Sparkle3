package com.ghostchu.btn.sparkle.openapi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.zip.ZipFile;

final class OpenApiHtmlExport {
    private OpenApiHtmlExport() {
    }

    static void write(Path target, byte[] document, Path viewerArchive) throws IOException {
        try (var archive = new ZipFile(viewerArchive.toFile())) {
            var bundle = resource(archive, "/bundles/redoc.standalone.js")
                    .replaceFirst("(?m)^//# sourceMappingURL=.*\\R?\\z", "")
                    .replace("https://cdn.redoc.ly/redoc/logo-mini.svg", embeddedLogo());
            if (bundle.toLowerCase(Locale.ROOT).contains("</script")) {
                throw new IOException("The OpenAPI viewer bundle cannot be embedded in a script element");
            }
            String spec = new String(document, StandardCharsets.UTF_8).replace("<", "\\u003c");
            String licenses = escapeHtml(resource(archive, "/LICENSE") + "\n"
                    + resource(archive, "/bundles/redoc.standalone.js.LICENSE.txt") + "\n"
                    + resource(archive, ".worker.js.LICENSE.txt"));
            Files.writeString(target, """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8">
                      <meta name="viewport" content="width=device-width, initial-scale=1">
                      <title>Sparkle BTN API Reference</title>
                      <style>body { margin: 0; }</style>
                    </head>
                    <body>
                      <noscript>This API reference requires JavaScript.</noscript>
                      <div id="api-reference"></div>
                      <pre id="viewer-licenses" hidden>%s</pre>
                      <script id="openapi-document" type="application/json">%s</script>
                      <script>
                    %s
                      </script>
                      <script>
                        const spec = JSON.parse(document.getElementById('openapi-document').textContent);
                        Redoc.init(spec, {
                          untrustedSpec: true,
                          theme: { typography: {
                            fontFamily: 'system-ui, sans-serif',
                            headings: { fontFamily: 'system-ui, sans-serif' }
                          } }
                        }, document.getElementById('api-reference'));
                      </script>
                    </body>
                    </html>
                    """.formatted(licenses, spec, bundle));
        }
    }

    private static String resource(ZipFile archive, String suffix) throws IOException {
        var entry = archive.stream()
                .filter(file -> file.getName().startsWith("META-INF/resources/webjars/redoc/")
                        && file.getName().endsWith(suffix))
                .findFirst().orElseThrow(() -> new IOException("Missing OpenAPI viewer resource " + suffix));
        try (var input = archive.getInputStream(entry)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;");
    }

    private static String embeddedLogo() throws IOException {
        try (var input = OpenApiHtmlExport.class.getResourceAsStream("/openapi/redoc-logo-mini.svg")) {
            if (input == null) throw new IOException("Missing embedded Redoc logo");
            return "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(input.readAllBytes());
        }
    }
}
