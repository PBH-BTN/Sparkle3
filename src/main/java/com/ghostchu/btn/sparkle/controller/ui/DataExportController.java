package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.DataExportModels.AcceptedExport;
import com.ghostchu.btn.sparkle.controller.ui.dto.DataExportModels.ExportOptions;
import com.ghostchu.btn.sparkle.controller.ui.dto.DataExportModels.ExportRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.export.DataExportService;
import com.ghostchu.btn.sparkle.service.export.ExportDownloadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.UUID;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;

@RestController
@Tag(name = "Data Export")
@RequestMapping("/api/ui/exports")
@RequiredArgsConstructor
public class DataExportController {
    private static final String COMPLETE_ARCHIVE_EXAMPLE = "data:application/x-xz;base64,"
            + "/Td6WFoAAATm1rRGAgAhARYAAAB0L+WjAQAZZGF5LGJ5dGVzCjIwMjYtMDYtMDEsMTAyNAoAAABYPPuuGPezogABMhogGJQwH7bzfQEAAAAABFla";
    private static final String ARCHIVE_RANGE_EXAMPLE = "data:application/x-xz;base64,"
            + "/Td6WFoAAATm1rRGAgAhARYAAAB0L+WjAQAZZGF5LGI=";

    private final DataExportService exports;
    private final ExportDownloadService downloads;

    @GetMapping("/options")
    @Operation(summary = "Read data export limits and availability",
        description = "Returns the current supporter's remaining daily export slots and localized export usage limits.")
    @ApiResponse(responseCode = "200", description = "The remaining daily quota and localized usage limits.",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "The caller is not eligible for data exports or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ExportOptions options(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(name = "language", in = ParameterIn.QUERY,
                description = "Language of the export limits. Values starting with en select English. Other values select Chinese.",
                schema = @Schema(type = "string", defaultValue = "zh"))
            @RequestParam(defaultValue = "zh") String language
    ) throws BusinessException {
        return exports.options(userId(principal), language);
    }

    @AuditWrite(module = DATA, operation = CREATE, target = Target.EXPORT)
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Queue a data export",
        description = "Queues an XZ-compressed CSV export for the current supporter. The request selects the dataset and its filters. Completion is delivered separately.")
    @ApiResponse(responseCode = "202", description = "Export queued. The response contains its identifier.",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The caller is not eligible to request exports or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "429", description = "The daily export limit or outstanding job limit was reached.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "The export storage pool is full.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AcceptedExport enqueue(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExportRequest.class),
                    examples = {
                        @ExampleObject(name = "bans", summary = "Ban history within a network", value = """
                        {
                          "category": "BANS",
                          "filters": {
                            "peerIp": "192.0.2.0/24"
                          },
                          "language": "en"
                        }
                        """),
                        @ExampleObject(name = "clients", summary = "Client discovery by client name", value = """
                        {
                          "category": "CLIENTS",
                          "filters": {
                            "peerClientName": "qBittorrent"
                          }
                        }
                        """),
                        @ExampleObject(name = "submissions", summary = "Owned applications' swarm submissions over seven days", value = """
                        {
                          "category": "SUBMISSIONS",
                          "filters": {
                            "days": 7,
                            "type": "swarm"
                          }
                        }
                        """),
                        @ExampleObject(name = "swarm", summary = "Swarm observations for a peer address", value = """
                        {
                          "category": "SWARM",
                          "filters": {
                            "peerIp": "2001:db8::10"
                          }
                        }
                        """),
                        @ExampleObject(name = "traffic", summary = "Daily traffic with no filters", value = """
                        {
                          "category": "TRAFFIC"
                        }
                        """)
                    }))
            @RequestBody ExportRequest body,
            HttpServletRequest request
    ) throws BusinessException {
        return new AcceptedExport(exports.enqueue(userId(principal), body, request.getRemoteAddr(),
                request.getHeader("User-Agent")));
    }

    @GetMapping("/{id}/download")
    @Operation(summary = "Download a completed data export",
        description = "Streams an XZ-compressed CSV to the signed-in supporter who owns the ready export. Supply the download token from the export notification as well as Sparkle authentication. Byte ranges refer to the compressed file. An If-Range mismatch returns the full file.",
        parameters = {
            @Parameter(name = "Range", in = ParameterIn.HEADER,
                description = "Optional single byte range for a partial download.",
                schema = @Schema(type = "string"),
                example = "bytes=0-31"),
            @Parameter(name = "If-Range", in = ParameterIn.HEADER,
                description = "Send the strong ETag received previously. A mismatch requests the whole file.",
                schema = @Schema(type = "string"),
                example = "\"123e4567-e89b-42d3-a456-426614174000\"")
        })
    @ApiResponse(responseCode = "200", description = "Complete export archive.",
        headers = {
            @Header(name = "Accept-Ranges", description = "Supported range unit.", schema = @Schema(type = "string", example = "bytes")),
            @Header(name = "Cache-Control", description = "The response is private and is not stored or transformed.", schema = @Schema(type = "string", example = "private, no-store, no-transform")),
            @Header(name = "Content-Disposition", description = "Attachment filename for the exported dataset.", schema = @Schema(type = "string", example = "attachment; filename=\"sparkle-bans-123e4567-e89b-42d3-a456-426614174000.csv.xz\"")),
            @Header(name = "Content-Encoding", description = "Byte offsets are preserved without additional transfer compression.", schema = @Schema(type = "string", example = "identity")),
            @Header(name = "Content-Length", description = "Number of compressed bytes in the complete archive or selected range.", schema = @Schema(type = "integer", format = "int64", example = "84")),
            @Header(name = "ETag", description = "Strong validator for this export.", schema = @Schema(type = "string", example = "\"123e4567-e89b-42d3-a456-426614174000\"")),
            @Header(name = "Referrer-Policy", description = "Prevents the download token from being sent as referrer data.", schema = @Schema(type = "string", example = "no-referrer"))
        },
        content = @Content(mediaType = "application/x-xz",
                schema = @Schema(type = "string", format = "binary", description = "XZ-compressed CSV export."),
                examples = @ExampleObject(name = "binaryBody", summary = "Sample compressed archive",
                        description = "The server sends raw bytes. The example embeds those bytes in a data URL.",
                        externalValue = COMPLETE_ARCHIVE_EXAMPLE)))
    @ApiResponse(responseCode = "206", description = "Requested portion of the compressed file.",
        headers = {
            @Header(name = "Accept-Ranges", description = "Supported range unit.", schema = @Schema(type = "string", example = "bytes")),
            @Header(name = "Cache-Control", description = "The response is private and is not stored or transformed.", schema = @Schema(type = "string", example = "private, no-store, no-transform")),
            @Header(name = "Content-Disposition", description = "Attachment filename for the exported dataset.", schema = @Schema(type = "string", example = "attachment; filename=\"sparkle-bans-123e4567-e89b-42d3-a456-426614174000.csv.xz\"")),
            @Header(name = "Content-Encoding", description = "Byte offsets are preserved without additional transfer compression.", schema = @Schema(type = "string", example = "identity")),
            @Header(name = "Content-Length", description = "Number of compressed bytes in the selected range.", schema = @Schema(type = "integer", format = "int64", example = "32")),
            @Header(name = "Content-Range", description = "Returned byte range and complete compressed file size.", schema = @Schema(type = "string", example = "bytes 0-31/84")),
            @Header(name = "ETag", description = "Strong validator for this export.", schema = @Schema(type = "string", example = "\"123e4567-e89b-42d3-a456-426614174000\"")),
            @Header(name = "Referrer-Policy", description = "Prevents the download token from being sent as referrer data.", schema = @Schema(type = "string", example = "no-referrer"))
        },
        content = @Content(mediaType = "application/x-xz",
                schema = @Schema(type = "string", format = "binary", description = "Requested bytes of the XZ-compressed CSV."),
                examples = @ExampleObject(name = "binaryBody", summary = "Sample compressed byte range",
                        description = "The first 32 bytes of the complete sample archive.", externalValue = ARCHIVE_RANGE_EXAMPLE)))
    @ApiResponse(responseCode = "403", description = "Only active supporter accounts can download exports.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string"),
                    examples = @ExampleObject(value = "Only supporters can download exports.")))
    @ApiResponse(responseCode = "404", description = "The export is missing, belongs to another account, is not ready, has expired, or the download token does not match.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string"),
                    examples = @ExampleObject(value = "This download link is invalid or has expired.")))
    @ApiResponse(responseCode = "416", description = "Only one satisfiable range of compressed bytes is accepted.",
        headers = @Header(name = "Content-Range", description = "Unsatisfied range and complete compressed file size.", schema = @Schema(type = "string", example = "bytes */84")),
        content = @Content)
    @ApiResponse(responseCode = "429", description = "This account has reached the limit of 32 concurrent downloads.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string"),
                    examples = @ExampleObject(value = "You already have 32 download connections. Close some and try again.")))
    @ApiResponse(responseCode = "503", description = "The archive or download capacity is temporarily unavailable.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string"),
                    examples = @ExampleObject(value = "The download is temporarily unavailable. Try again later.")))
    public void download(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Export UUID from the queued response or completion notification.",
                required = true,
                schema = @Schema(type = "string", format = "uuid"))
            @PathVariable UUID id,
            @Parameter(name = "token", in = ParameterIn.QUERY,
                description = "Download token supplied in the export completion notification.",
                required = true,
                schema = @Schema(type = "string", pattern = "^[A-Za-z0-9_-]{43}$"),
                example = "example-00000000000000000000000000000000000")
            @RequestParam(required = false) String token,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        try {
            downloads.download(exports.authorizeDownload(userId(principal), id, token), request, response);
        } catch (BusinessException exception) {
            response.setStatus(exception.getStatusCode().value());
            response.setContentType("text/plain;charset=UTF-8");
            if (!"HEAD".equals(request.getMethod())) {
                response.getWriter().write(downloadError(exception, "zh".equals(request.getLocale().getLanguage())));
            }
        }
    }

    @RequestMapping(value = "/{id}/download", method = RequestMethod.HEAD)
    @Operation(summary = "Read download headers for a completed data export",
        description = "Returns archive headers without streaming the file or using a concurrent download slot. Use the owner account and the download token from the export notification. Range and If-Range select the same headers as GET.",
        parameters = {
            @Parameter(name = "Range", in = ParameterIn.HEADER,
                description = "Optional single byte range for a partial download.",
                schema = @Schema(type = "string"),
                example = "bytes=0-31"),
            @Parameter(name = "If-Range", in = ParameterIn.HEADER,
                description = "Send the strong ETag received previously. A mismatch requests the whole file.",
                schema = @Schema(type = "string"),
                example = "\"123e4567-e89b-42d3-a456-426614174000\"")
        })
    @ApiResponse(responseCode = "200", description = "Complete export archive.",
        headers = {
            @Header(name = "Accept-Ranges", description = "Supported range unit.", schema = @Schema(type = "string", example = "bytes")),
            @Header(name = "Cache-Control", description = "The response is private and is not stored or transformed.", schema = @Schema(type = "string", example = "private, no-store, no-transform")),
            @Header(name = "Content-Disposition", description = "Attachment filename for the exported dataset.", schema = @Schema(type = "string", example = "attachment; filename=\"sparkle-bans-123e4567-e89b-42d3-a456-426614174000.csv.xz\"")),
            @Header(name = "Content-Encoding", description = "Byte offsets are preserved without additional transfer compression.", schema = @Schema(type = "string", example = "identity")),
            @Header(name = "Content-Length", description = "Number of compressed bytes in the complete archive or selected range.", schema = @Schema(type = "integer", format = "int64", example = "84")),
            @Header(name = "ETag", description = "Strong validator for this export.", schema = @Schema(type = "string", example = "\"123e4567-e89b-42d3-a456-426614174000\"")),
            @Header(name = "Referrer-Policy", description = "Prevents the download token from being sent as referrer data.", schema = @Schema(type = "string", example = "no-referrer"))
        })
    @ApiResponse(responseCode = "206", description = "Requested portion of the compressed file.",
        headers = {
            @Header(name = "Accept-Ranges", description = "Supported range unit.", schema = @Schema(type = "string", example = "bytes")),
            @Header(name = "Cache-Control", description = "The response is private and is not stored or transformed.", schema = @Schema(type = "string", example = "private, no-store, no-transform")),
            @Header(name = "Content-Disposition", description = "Attachment filename for the exported dataset.", schema = @Schema(type = "string", example = "attachment; filename=\"sparkle-bans-123e4567-e89b-42d3-a456-426614174000.csv.xz\"")),
            @Header(name = "Content-Encoding", description = "Byte offsets are preserved without additional transfer compression.", schema = @Schema(type = "string", example = "identity")),
            @Header(name = "Content-Length", description = "Number of compressed bytes in the selected range.", schema = @Schema(type = "integer", format = "int64", example = "32")),
            @Header(name = "Content-Range", description = "Returned byte range and complete compressed file size.", schema = @Schema(type = "string", example = "bytes 0-31/84")),
            @Header(name = "ETag", description = "Strong validator for this export.", schema = @Schema(type = "string", example = "\"123e4567-e89b-42d3-a456-426614174000\"")),
            @Header(name = "Referrer-Policy", description = "Prevents the download token from being sent as referrer data.", schema = @Schema(type = "string", example = "no-referrer"))
        })
    @ApiResponse(responseCode = "403", description = "Only active supporter accounts can download exports.")
    @ApiResponse(responseCode = "404", description = "The export is missing, belongs to another account, is not ready, has expired, or the download token does not match.")
    @ApiResponse(responseCode = "416", description = "Only one satisfiable range of compressed bytes is accepted.",
        headers = @Header(name = "Content-Range", description = "Unsatisfied range and complete compressed file size.", schema = @Schema(type = "string", example = "bytes */84")),
        content = @Content)
    public void downloadHeaders(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Export UUID from the queued response or completion notification.",
                required = true,
                schema = @Schema(type = "string", format = "uuid"))
            @PathVariable UUID id,
            @Parameter(name = "token", in = ParameterIn.QUERY,
                description = "Download token supplied in the export completion notification.",
                required = true,
                schema = @Schema(type = "string", pattern = "^[A-Za-z0-9_-]{43}$"),
                example = "example-00000000000000000000000000000000000")
            @RequestParam(required = false) String token,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws IOException {
        download(principal, id, token, request, response);
    }

    private static String downloadError(BusinessException exception, boolean chinese) {
        return switch (exception.getStatusCode().value()) {
            case 401 -> chinese ? "请登录后再下载。" : "Sign in to download this file.";
            case 403 -> chinese ? "只有支持者可以下载导出文件。" : "Only supporters can download exports.";
            case 404 -> chinese ? "下载链接无效或已过期。" : "This download link is invalid or has expired.";
            case 429 -> chinese ? "已达到 32 个并发下载连接。请关闭部分连接后重试。"
                    : "You already have 32 download connections. Close some and try again.";
            default -> chinese ? "下载暂时不可用，请稍后重试。" : "The download is temporarily unavailable. Try again later.";
        };
    }

    private static long userId(SparkleUserDetails principal) throws BusinessException {
        if (principal == null) throw new BusinessException(HttpStatus.UNAUTHORIZED, "Authentication required");
        return principal.getUserId();
    }
}
