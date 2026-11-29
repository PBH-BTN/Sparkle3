package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.NotificationPreferenceUpdate;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.NotificationPreferencesResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.NotificationPreferencesUpdate;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.NotificationPreferenceView;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.NotificationPreference;
import com.ghostchu.btn.sparkle.service.NotificationPreferenceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Notification Preference")
@RequestMapping("/api/ui/notifications")
@RequiredArgsConstructor
public class NotificationPreferenceApiController {
    private final NotificationPreferenceService preferenceService;

    @GetMapping("/preferences")
    @Operation(summary = "Read notification preferences",
        description = "Lists all effective notification preferences. Legal and account security delivery is mandatory. Data export notifications require inbox delivery. Each category reports the current inbox and email settings and whether the preference is locked.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public NotificationPreferencesResponse get(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return response(preferenceService.list(currentUserId(principal)));
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/preferences")
    @Operation(summary = "Update notification preferences",
        description = "Updates the supplied categories and returns all effective preferences. Category keys are case-insensitive. Omitted channel values retain their existing settings. Mandatory channels remain enabled.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public NotificationPreferencesResponse update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = NotificationPreferencesUpdate.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "preferences": [
                            {
                              "category": "DIRECT_MESSAGE",
                              "emailEnabled": false,
                              "inboxEnabled": true
                            }
                          ]
                        }
                        """)
                    }))
            @RequestBody NotificationPreferencesUpdate request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        if (request == null || request.preferences() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Notification preferences are required");
        }
        Map<NotificationCategory, Boolean[]> updates = new EnumMap<>(NotificationCategory.class);
        for (NotificationPreferenceUpdate item : request.preferences()) {
            NotificationCategory category = NotificationCategory.parse(item.category())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Unsupported notification category"
                    ));
            updates.put(category, new Boolean[]{item.inboxEnabled(), item.emailEnabled()});
        }
        return response(preferenceService.update(currentUserId(principal), updates));
    }

    private NotificationPreferencesResponse response(List<NotificationPreference> preferences) {
        return new NotificationPreferencesResponse(preferences.stream()
                .map(preference -> new NotificationPreferenceView(
                        preference.category().name(),
                        preference.inboxEnabled(),
                        preference.emailEnabled(),
                        preference.locked()
                ))
                .toList());
    }

    private long currentUserId(SparkleUserDetails principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return principal.getUserId();
    }
}
