package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Classifier;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtClassifierModels.Preview;
import com.ghostchu.btn.sparkle.service.BtClassifierService;
import java.util.List;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.BtExtensionService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/bt-extensions")
@RequiredArgsConstructor
public class AdminBtExtensionController {
    private final BtExtensionService service;
    private final BtClassifierService classifier;

    @GetMapping("/classifier")
    @Operation(summary = "Read import classifier", description = "Returns the tag vocabulary and ordered tagging rules for administrators.")
    @ApiResponse(responseCode = "200", description = "Classifier settings", useReturnTypeSchema = true)
    public Classifier classifier() throws BusinessException {
        return classifier.read();
    }

    @PutMapping("/classifier")
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS)
    @Operation(summary = "Save import classifier", description = "Replaces the classifier for subsequent catalog imports. Existing assignments remain until reimport.")
    @ApiResponse(responseCode = "200", description = "Saved classifier", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid tags or rules")
    public Classifier saveClassifier(@Parameter(hidden = true) @AuthenticationPrincipal SparkleUserDetails principal,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(schema = @Schema(implementation = Classifier.class),
                            examples = @ExampleObject(name = "request", value = """
                                    {"enabled":false,"tags":["Video"],"rules":[]}
                                    """)))
            @RequestBody Classifier settings) throws BusinessException {
        return classifier.save(settings, principal.getUserId());
    }

    @PostMapping("/classifier/preview")
    @AuditWrite(module = INTEGRATIONS, operation = com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE)
    @Operation(summary = "Preview import tags", description = "Tests unsaved rules even when import classification is off. No changes are saved.")
    @ApiResponse(responseCode = "200", description = "Matched tags", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid preview")
    public List<String> preview(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(schema = @Schema(implementation = Preview.class),
                            examples = @ExampleObject(name = "request", value = """
                                    {"classifier":{"enabled":false,"tags":[],"rules":[]},"name":"sample.mkv","sizeMiB":100}
                                    """)))
            @RequestBody Preview preview) throws BusinessException {
        return classifier.preview(preview);
    }

    @GetMapping("/classifier/torrents/{id}")
    @Operation(summary = "Inspect imported tags", description = "Returns saved labels for one existing non-private torrent. Other IDs yield an empty list.")
    @ApiResponse(responseCode = "200", description = "Stored tags", useReturnTypeSchema = true)
    public List<String> tags(@Parameter(description = "Torrent ID") @PathVariable long id) {
        return classifier.lookup(id);
    }

    @GetMapping
    @Operation(summary = "Read BT extension settings without node tokens (admin only)",
            description = "Returns collection policy and registered origins. Stored tokens are omitted.")
    @ApiResponse(responseCode = "200", description = "Settings", useReturnTypeSchema = true)
    public BtExtensionSettings read() {
        return service.read();
    }

    @PutMapping
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS)
    @Operation(summary = "Replace BT extension settings and node list (admin only)",
            description = "Omitting a node removes it. Blank tokens retain credentials only for unchanged origins.")
    @ApiResponse(responseCode = "200", description = "Saved settings without tokens", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid collection settings")
    public BtExtensionSettings save(@Parameter(hidden = true) @AuthenticationPrincipal SparkleUserDetails principal,
                                    @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Collection settings", required = true,
                                            content = @Content(mediaType = "application/json", schema = @Schema(implementation = BtExtensionSettings.class),
                                                    examples = @ExampleObject(name = "request", value = """
                                                            {"visible":true,"enabled":true,"catalog":true,"fillName":true,"minutes":5,"seconds":10,"trackers":[],"nodes":[]}
                                                            """)))
                                    @RequestBody BtExtensionSettings settings) throws BusinessException {
        service.save(settings, principal.getUserId());
        service.pushPolicy();
        return service.read();
    }
}
