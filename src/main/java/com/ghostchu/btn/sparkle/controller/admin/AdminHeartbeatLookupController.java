package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.ApplicationMatch;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.IpMatch;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AdminHeartbeatLookupService;
import com.ghostchu.btn.sparkle.wrapper.StdResp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@Tag(name = "BTN heartbeat administration")
@RequestMapping("/api/admin/heartbeat-lookup")
@RequiredArgsConstructor
public class AdminHeartbeatLookupController {
    private final AdminHeartbeatLookupService service;

    @Operation(summary = "Find BTN applications by heartbeat IP",
            description = "Finds applications and their current owners from retained BTN heartbeats matching an IP or CIDR.")
    @ApiResponse(responseCode = "200", description = "Page of matching applications, most recent matching heartbeat first.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The IP address, CIDR, or pagination parameters are invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping
    public PageResult<ApplicationMatch> lookup(
            @Parameter(description = "IPv4 or IPv6 address or CIDR.", example = "192.0.2.0/24")
            @RequestParam String ip,
            @Parameter(description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Requested page size, clamped to 1–100.")
            @RequestParam(defaultValue = "20") int size
    ) throws BusinessException {
        return service.lookup(ip, page, size);
    }

    @Operation(summary = "Find heartbeat IPs by BTN application",
            description = "Finds retained heartbeat IP addresses associated with a BTN application ID.")
    @ApiResponse(responseCode = "200", description = "Page of matching heartbeat IP addresses, most recent heartbeat first.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The application ID or pagination parameters are invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/ips")
    public PageResult<IpMatch> lookupIps(
            @Parameter(description = "Public BTN application ID.", example = "btn-app-id")
            @RequestParam String appId,
            @Parameter(description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Requested page size, clamped to 1–100.")
            @RequestParam(defaultValue = "20") int size
    ) throws BusinessException {
        return service.lookupIps(appId, page, size);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<StdResp<Void>> invalidParameters() {
        return ResponseEntity.badRequest().body(new StdResp<>(false, "Check the query and pagination parameters", null));
    }
}
