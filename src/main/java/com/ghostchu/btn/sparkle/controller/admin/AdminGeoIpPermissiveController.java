package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.entity.GeoIpPermissiveEntry;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService.GenerationStatus;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.btn.AdminBtnConfigService;
import com.ghostchu.btn.sparkle.service.btn.BtnConfigCatalog;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "GeoIP permissive list")
@RequestMapping("/api/admin/geoip-permissive")
@RequiredArgsConstructor
public class AdminGeoIpPermissiveController {
    private static final String DELIVERY_ENABLED_KEY =
            BtnConfigCatalog.key("ruleIpPermissivelist", "enabled");

    private final GeoIpPermissiveService service;
    private final AnalyseModuleConfigService moduleConfigService;
    private final AnalyseModuleScheduler moduleScheduler;
    private final BtnRuntimeConfigService btnRuntimeConfigService;
    private final AdminBtnConfigService adminBtnConfigService;

    @Operation(
            summary = "List GeoIP permissive region entries",
            description = "Lists GeoIP permissive region entries in ID order with configured location names, enable "
                    + "flags, and matched heartbeat IP counts."
    )
    @ApiResponse(responseCode = "200", description = "Configured region entries and matched IP counts.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<GeoIpPermissiveEntry> list() {
        return service.listEntries();
    }

    @Operation(
            summary = "Read GeoIP permissive generation status and switches",
            description = "Returns the current GeoIP permissive list generation status along with the module enable "
                    + "switch and the global ip_permissivelist delivery switch."
    )
    @ApiResponse(responseCode = "200", description = "Current generation status, counters, and switch states.",
            useReturnTypeSchema = true)
    @GetMapping("/status")
    public StatusResponse status() {
        return toStatusResponse(service.status());
    }

    @Operation(
            summary = "Toggle GeoIP permissive module or BTN delivery switch",
            description = "Updates the GeoIP permissive analysis module enable switch and/or the global BTN "
                    + "ip_permissivelist capability delivery switch without modifying scheduled cron expressions."
    )
    @ApiResponse(responseCode = "200", description = "Updated generation status and switch states.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "Neither moduleEnabled nor deliveryEnabled was supplied.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE)
    @PutMapping("/toggles")
    public StatusResponse updateToggles(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "moduleEnabled": true,
                      "deliveryEnabled": true
                    }
                    """)))
            @RequestBody ToggleRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null || (request.moduleEnabled() == null && request.deliveryEnabled() == null)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least one switch value is required");
        }
        Long operatorId = operatorId(principal);
        if (request.deliveryEnabled() != null) {
            adminBtnConfigService.updateGroup(
                    "rule-delivery",
                    Map.of(DELIVERY_ENABLED_KEY, Boolean.toString(request.deliveryEnabled())),
                    operatorId
            );
        }
        GenerationStatus currentStatus = service.status();
        if (request.moduleEnabled() != null) {
            moduleConfigService.update(
                    GeoIpPermissiveService.MODULE_ID,
                    Map.of("enabled", Boolean.toString(request.moduleEnabled())),
                    operatorId
            );
            moduleScheduler.refreshSchedules();
            if (Boolean.TRUE.equals(request.moduleEnabled())) {
                currentStatus = service.requestRefresh(operatorId);
            }
        }
        return toStatusResponse(currentStatus);
    }

    @Operation(
            summary = "Regenerate the GeoIP permissive list",
            description = "Starts background heartbeat IP matching for configured permissive regions. If generation "
                    + "is already running, schedules another pass and returns current status."
    )
    @ApiResponse(responseCode = "200", description = "Current or newly started generation status.",
            useReturnTypeSchema = true)
    @AuditWrite(module = CONFIGURATION, operation = EXECUTE)
    @PostMapping("/refresh")
    public StatusResponse refresh(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return toStatusResponse(service.requestRefresh(operatorId(principal)));
    }

    @Operation(
            summary = "Read generated permissive IPs for a region",
            description = "Returns the cached generated heartbeat IP list for a GeoIP permissive region entry. Content "
                    + "is an empty string until the entry has generated output."
    )
    @ApiResponse(responseCode = "200", description = "Generated IP list text stored for the selected region.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The GeoIP permissive entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/{id}/generated-content")
    public GeneratedContentResponse generatedContent(
            @Parameter(description = "Numeric GeoIP permissive entry ID.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        return new GeneratedContentResponse(service.getGeneratedEntryContent(id));
    }

    @Operation(
            summary = "Add a GeoIP permissive region entry",
            description = "Adds a country, province, or city region to the GeoIP permissive list and requests refresh."
    )
    @ApiResponse(responseCode = "200", description = "Created entry before background generation completes.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The country code, province, or city is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "An entry already exists for this country, province, and city.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = CREATE)
    @PostMapping
    public GeoIpPermissiveEntry create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "countryCode": "CN",
                      "province": "广东省",
                      "city": "广州市",
                      "enabled": true
                    }
                    """)))
            @RequestBody EntryRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return service.createEntry(
                request.countryCode(),
                request.province(),
                request.city(),
                request.enabled(),
                operatorId(principal)
        );
    }

    @Operation(
            summary = "Update a GeoIP permissive region entry",
            description = "Updates an existing region and its enable flag, resets generated counts, and requests "
                    + "regeneration."
    )
    @ApiResponse(responseCode = "200", description = "Updated region entry with counts reset for regeneration.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The country code, province, or city is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The GeoIP permissive entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "An entry already exists for this country, province, and city.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE)
    @PutMapping("/{id}")
    public GeoIpPermissiveEntry update(
            @Parameter(description = "Numeric GeoIP permissive entry ID.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "countryCode": "CN",
                      "province": "广东省",
                      "city": "",
                      "enabled": false
                    }
                    """)))
            @RequestBody EntryRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return service.updateEntry(
                id,
                request.countryCode(),
                request.province(),
                request.city(),
                request.enabled(),
                operatorId(principal)
        );
    }

    @Operation(
            summary = "Delete a GeoIP permissive region entry",
            description = "Deletes the region entry and its cached output, then requests background regeneration."
    )
    @ApiResponse(responseCode = "200", description = "The region and its cached IPs were removed.", content = @Content)
    @ApiResponse(responseCode = "404",
            description = "The GeoIP permissive entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = DELETE)
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(description = "Numeric GeoIP permissive entry ID.", required = true)
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        service.deleteEntry(id, operatorId(principal));
    }

    private StatusResponse toStatusResponse(GenerationStatus status) {
        return new StatusResponse(
                status.running(),
                status.lastStartedAt(),
                status.lastFinishedAt(),
                status.lastDurationMs(),
                status.enabledEntries(),
                status.ipv4Count(),
                status.ipv6Count(),
                status.trigger(),
                status.triggeredBy(),
                status.lastError(),
                moduleConfigService.isEnabled(GeoIpPermissiveService.MODULE_ID),
                btnRuntimeConfigService.booleanValue("ruleIpPermissivelist", "enabled")
        );
    }

    private Long operatorId(SparkleUserDetails principal) {
        return principal == null ? null : principal.getUserId();
    }

    public record EntryRequest(
            @Schema(description = "Two-letter country code. Normalized to uppercase; defaults to CN when blank.",
                    example = "CN", defaultValue = "CN")
            String countryCode,
            @Schema(description = "Optional province or state name, up to 100 characters after trimming.",
                    example = "广东省")
            String province,
            @Schema(description = "Optional city name, up to 100 characters after trimming.",
                    example = "广州市")
            String city,
            @Schema(description = "Whether the region contributes heartbeat IPs to the permissive list.",
                    example = "true")
            boolean enabled
    ) {
    }

    public record ToggleRequest(
            @Schema(description = "Whether the GeoIP permissive analysis module is enabled.", nullable = true)
            Boolean moduleEnabled,
            @Schema(description = "Whether the BTN ip_permissivelist capability is enabled for client delivery.", nullable = true)
            Boolean deliveryEnabled
    ) {
    }

    public record StatusResponse(
            @Schema(description = "Running.")
            boolean running,
            @Schema(description = "Last Started At as an ISO 8601 date-time.")
            OffsetDateTime lastStartedAt,
            @Schema(description = "Last Finished At as an ISO 8601 date-time.")
            OffsetDateTime lastFinishedAt,
            @Schema(description = "Last Duration Ms.")
            long lastDurationMs,
            @Schema(description = "Enabled Entries.")
            int enabledEntries,
            @Schema(description = "Ipv4 Count.")
            int ipv4Count,
            @Schema(description = "Ipv6 Count.")
            int ipv6Count,
            @Schema(description = "Trigger.")
            String trigger,
            @Schema(description = "Triggered By.")
            Long triggeredBy,
            @Schema(description = "Last Error.")
            String lastError,
            @Schema(description = "Whether the GeoIP permissive analysis module is currently enabled.")
            boolean moduleEnabled,
            @Schema(description = "Whether the BTN ip_permissivelist capability is currently enabled.")
            boolean deliveryEnabled
    ) {
    }

    public record GeneratedContentResponse(
            @Schema(description = "Generated permissive IP text for the selected region. Empty before generation completes.",
                    example = "192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省 / 广州市")
            String content
    ) {
    }
}
