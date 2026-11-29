package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.entity.GeoIpCityBlacklistEntry;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.GeoIpCityBlacklistService;
import com.ghostchu.btn.sparkle.service.GeoIpCityBlacklistService.GenerationStatus;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "GeoIP city blacklist")
@RequestMapping("/api/admin/geoip-city-blacklist")
@RequiredArgsConstructor
public class AdminGeoIpCityBlacklistController {
    private final GeoIpCityBlacklistService service;

    @Operation(
            summary = "List GeoIP city blacklist entries",
            description = "Lists city-level GeoIP blacklist entries in ID order with configured location names, enable "
                    + "flags and generated CIDR counts."
    )
    @ApiResponse(responseCode = "200", description = "Configured location entries and generated CIDR counts.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<GeoIpCityBlacklistEntry> list() {
        return service.listEntries();
    }

    @Operation(
            summary = "Read GeoIP blacklist generation status",
            description = "Returns the current GeoIP blacklist generation status, including progress and the last "
                    + "completion information."
    )
    @ApiResponse(responseCode = "200", description = "Current generation status and result counters.",
            useReturnTypeSchema = true)
    @GetMapping("/status")
    public GenerationStatus status() {
        return service.status();
    }

    @Operation(
            summary = "Regenerate the GeoIP city blacklist",
            description = "Starts background CIDR generation from the configured city blacklist. If generation is already "
                    + "running, schedules another pass and returns current status."
    )
    @ApiResponse(responseCode = "200", description = "Current or newly started generation status.",
            useReturnTypeSchema = true)
    @AuditWrite(module = CONFIGURATION, operation = EXECUTE)
    @PostMapping("/refresh")
    public GenerationStatus refresh(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return service.requestRefresh(operatorId(principal));
    }

    @Operation(
            summary = "Read generated CIDRs for a city",
            description = "Returns the cached generated CIDR text for a city blacklist entry. Content is an empty string "
                    + "until the entry has generated output."
    )
    @ApiResponse(responseCode = "200", description = "Generated CIDR text stored for the selected city.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The GeoIP blacklist entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/{id}/generated-content")
    public GeneratedContentResponse generatedContent(
            @Parameter(description = "Numeric GeoIP city blacklist entry ID.", required = true)
            @PathVariable long id
    )
            throws BusinessException {
        return new GeneratedContentResponse(service.getGeneratedEntryContent(id));
    }

    @Operation(
            summary = "Add a GeoIP city blacklist entry",
            description = "Adds a city to the configured blacklist and requests CIDR generation."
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
    public GeoIpCityBlacklistEntry create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "countryCode": "CA",
                      "province": "Ontario",
                      "city": "Ottawa",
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
            summary = "Update a GeoIP city blacklist entry",
            description = "Updates an existing city and its enable flag, resets the generated counts and requests "
                    + "regeneration."
    )
    @ApiResponse(responseCode = "200", description = "Updated location entry with counts reset for regeneration.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The country code, province, or city is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The GeoIP blacklist entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "An entry already exists for this country, province, and city.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE)
    @PutMapping("/{id}")
    public GeoIpCityBlacklistEntry update(
            @Parameter(description = "Numeric GeoIP city blacklist entry ID.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "countryCode": "CA",
                      "province": "Ontario",
                      "city": "Ottawa",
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
            summary = "Delete a GeoIP city blacklist entry",
            description = "Deletes the city blacklist entry and its cached text, then requests background regeneration."
    )
    @ApiResponse(responseCode = "200", description = "The location and its cached CIDRs were removed.", content = @Content)
    @ApiResponse(responseCode = "404",
            description = "The GeoIP blacklist entry does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = DELETE)
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(description = "Numeric GeoIP city blacklist entry ID.", required = true)
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        service.deleteEntry(id, operatorId(principal));
    }

    private Long operatorId(SparkleUserDetails principal) {
        return principal == null ? null : principal.getUserId();
    }

    public record EntryRequest(
            @Schema(description = "Two-letter country code. The server normalizes it to uppercase and uses CN for a blank or omitted value.",
                    example = "CA", defaultValue = "CN")
            String countryCode,
            @Schema(description = "Province name, from 1 to 100 characters after trimming.", example = "Ontario",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String province,
            @Schema(description = "City name, from 1 to 100 characters after trimming.", example = "Ottawa",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String city,
            @Schema(description = "Whether the city contributes to the generated blacklist.", example = "true")
            boolean enabled
    ) {
    }

    public record GeneratedContentResponse(
            @Schema(description = "Generated CIDR text for the selected city. Empty before generation completes.",
                    example = "192.0.2.0/24")
            String content
    ) {
    }
}
