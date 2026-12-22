package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.*;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.RULE;

@RestController
@RequestMapping("/api/ui/ip-tags")
@RequiredArgsConstructor
public class UserIpTagController {
    private final IpTagService service;

    @GetMapping("/categories")
    @Operation(summary = "List IP tag categories", description = "Returns available IP tag categories for logged-in users.")
    public List<TagCategory> categories() {
        return service.listCategories();
    }

    @GetMapping("/options")
    @Operation(summary = "List approved IP tags", description = "Returns approved IP tags that users can apply to IP addresses.")
    public List<UserTagOption> options() {
        return service.listApprovedOptions();
    }

    @PostMapping("/submit")
    @Operation(summary = "Submit a user IP tag", description = "Submits an IP tagging request using an existing approved tag or requesting a new tag.")
    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = RULE)
    public UserTagSubmitResult submit(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = UserTagSubmit.class),
                            examples = @ExampleObject(name = "submit", value = """
                                    {"tagId":1,"networks":["192.0.2.1/24"]}
                                    """)))
            @RequestBody UserTagSubmit request,
            @AuthenticationPrincipal SparkleUserDetails principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return service.submitUserTag(principal.getUserId(), request);
    }
}
