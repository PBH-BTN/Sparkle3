package com.ghostchu.btn.sparkle.controller.integration;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.MemberPlatformService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;

/**
 * Receives provider webhooks. Patreon sends JSON with an HMAC-MD5 signature;
 * Ko-fi sends a form field named {@code data} with a verification token inside
 * the payload. Both are acknowledged with HTTP 200 so providers stop retrying.
 */
@RestController
@RequestMapping("/api/integrations/memberships")
@RequiredArgsConstructor
@SecurityRequirement(name = "PatreonWebhookSignature")
@SecurityRequirement(name = "MembershipWebhookToken")
@SecurityRequirement
public class MemberPlatformWebhookController {
    private static final String SUMMARY = "Receive a membership provider webhook";
    private static final String DESCRIPTION = """
            Verifies a provider-native event and updates the membership transaction ledger.
            Patreon sends JSON:API with an HMAC-MD5 signature over the original JSON text in X-Patreon-Signature.
            Ko-fi can send JSON or a URL-encoded data field containing JSON. Ko-fi uses verification_token,
            with X-Sparkle-Token as the fallback. The JSON text is limited to 1,048,576 characters.
            A valid Patreon event without a qualifying member is acknowledged with zero records.
            """;
    private static final String INVALID_PAYLOAD = "The provider is unsupported, the JSON is missing, malformed, "
            + "or too long, or the Ko-fi transaction ID is absent.";
    private static final String INVALID_CREDENTIAL = "The provider signature or verification token is missing or invalid.";
    private static final String PROVIDER_UNAVAILABLE = "The provider integration or webhook credential is not configured.";
    private static final String PATREON_EVENT = """
            {
              "data": {
                "id": "member-123",
                "type": "member",
                "attributes": {"currently_entitled_amount_cents": 500, "patron_status": "active_patron"}
              },
              "included": [{"type": "campaign", "id": "campaign-123", "attributes": {"currency": "USD"}}]
            }
            """;
    private static final String KOFI_EVENT = """
            {"verification_token":"example-placeholder","type":"Donation","kofi_transaction_id":"transaction-123",
             "timestamp":"2026-01-01T12:00:00Z","amount":"5.00","currency":"USD"}
            """;

    private final MemberPlatformService memberPlatformService;
    private final ObjectMapper objectMapper;

    @Operation(summary = SUMMARY, description = DESCRIPTION,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                required = true, description = "Patreon JSON:API event or Ko-fi payment event.",
                content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = @Schema(anyOf = {PatreonEvent.class, KofiPayment.class}),
                        examples = {
                                @ExampleObject(name = "patreon", summary = "Patreon member event", value = PATREON_EVENT),
                                @ExampleObject(name = "kofi", summary = "Ko-fi payment event", value = KOFI_EVENT)
                        })))
    @ApiResponse(responseCode = "200", description = "The event was accepted. The records count may be zero.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = WebhookReceipt.class),
                    examples = @ExampleObject(value = "{\"accepted\":true,\"records\":1}")))
    @ApiResponse(responseCode = "400", description = INVALID_PAYLOAD,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "401", description = INVALID_CREDENTIAL,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = PROVIDER_UNAVAILABLE,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = IGNORE)
    @PostMapping(
            value = "/{provider}",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public Map<String, Object> receiveJson(
            @Parameter(description = "Case-insensitive webhook provider key.",
                    schema = @Schema(allowableValues = {"patreon", "kofi"})) @PathVariable String provider,
            @Parameter(hidden = true) @RequestHeader(name = "X-Sparkle-Token", required = false) String token,
            @Parameter(hidden = true) @RequestHeader(name = "X-Patreon-Signature", required = false)
            String signature,
            @RequestBody String body
    ) throws BusinessException {
        JsonNode payload = parse(body);
        Map<String, String> headers = signature == null || signature.isBlank()
                ? Map.of()
                : Map.of("x-patreon-signature", signature);
        int accepted = memberPlatformService.ingestWebhook(
                memberPlatformService.parseProvider(provider),
                token,
                body,
                payload,
                headers
        );
        return Map.of("accepted", true, "records", accepted);
    }

    @Operation(summary = SUMMARY, description = DESCRIPTION,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true, description = "Form field containing the JSON-encoded Ko-fi event.",
                    content = @Content(mediaType = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                            schema = @Schema(implementation = KofiForm.class),
                            examples = @ExampleObject(name = "kofiForm", summary = "Ko-fi form submission", value = """
                                    {"data":"{\\"verification_token\\":\\"example-placeholder\\",\\"type\\":\\"Donation\\",\\"kofi_transaction_id\\":\\"transaction-123\\",\\"amount\\":\\"5.00\\",\\"currency\\":\\"USD\\"}"}
                                    """))))
    @ApiResponse(responseCode = "200", description = "The event was accepted. The records count may be zero.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = WebhookReceipt.class),
                    examples = @ExampleObject(value = "{\"accepted\":true,\"records\":1}")))
    @ApiResponse(responseCode = "400", description = INVALID_PAYLOAD,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "401", description = INVALID_CREDENTIAL,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = PROVIDER_UNAVAILABLE,
            content = @Content(schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = IGNORE)
    @PostMapping(
            value = "/{provider}",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE
    )
    public Map<String, Object> receiveForm(
            @Parameter(description = "Case-insensitive provider key. Ko-fi accepts this form encoding.",
                    schema = @Schema(allowableValues = {"patreon", "kofi"})) @PathVariable String provider,
            @Parameter(hidden = true) @RequestHeader(name = "X-Sparkle-Token", required = false) String token,
            @Parameter(hidden = true) @RequestParam(name = "data", required = false) String data
    ) throws BusinessException {
        if (data == null || data.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Webhook form payload is missing data");
        }
        JsonNode payload = parse(data);
        int accepted = memberPlatformService.ingestWebhook(
                memberPlatformService.parseProvider(provider),
                token,
                data,
                payload,
                Map.of()
        );
        return Map.of("accepted", true, "records", accepted);
    }

    private JsonNode parse(String body) throws BusinessException {
        if (body == null || body.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Webhook payload is empty");
        }
        if (body.length() > 1_048_576) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Webhook payload is too large");
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Webhook payload is not valid JSON");
        }
    }

    public record WebhookReceipt(
            @Schema(description = "True after verification and processing.", requiredMode = Schema.RequiredMode.REQUIRED)
            boolean accepted,
            @Schema(description = "Number of transaction records ingested.", minimum = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED) int records
    ) {
    }

    public record KofiForm(
            @Schema(description = "JSON-encoded Ko-fi payment event.", maxLength = 1_048_576,
                    requiredMode = Schema.RequiredMode.REQUIRED) String data
    ) {
    }

    @Schema(description = "Ko-fi payment event.", example = KOFI_EVENT)
    public record KofiPayment(
            @Schema(description = "Ko-fi verification token, used before the fallback header.") String verification_token,
            @Schema(description = "Provider event type.", example = "Donation") String type,
            @Schema(description = "Preferred transaction ID. Supply this or message_id.") String kofi_transaction_id,
            @Schema(description = "Fallback event identifier when transaction ID is absent.") String message_id,
            @Schema(description = "Timestamp of the provider event.") OffsetDateTime timestamp,
            @Schema(description = "Payment amount.", types = {"string", "number"}) String amount,
            @Schema(description = "Currency code. Defaults to the configured provider currency.") String currency,
            @Schema(description = "Sender display name.") String from_name,
            @Schema(description = "Preferred sender email address.", format = "email") String email,
            @Schema(description = "Alternative sender email address.", format = "email") String from_email,
            @Schema(description = "Alternate email field from older events.", format = "email") String fromEmail,
            @Schema(description = "Whether this is a recurring payment.") Boolean is_subscription_payment,
            @Schema(description = "Name of the subscription tier.") String tier_name,
            @Schema(description = "Items included in a shop order.") List<KofiShopItem> shop_items
    ) {
    }

    public record KofiShopItem(
            @Schema(description = "Provider shop item code.") String direct_link_code,
            @Schema(description = "Selected item variation.") String variation_name
    ) {
    }

    @Schema(description = "Patreon JSON:API member event.", example = PATREON_EVENT)
    public record PatreonEvent(
            @Schema(description = "Primary JSON:API resource. Sparkle processes resources of type member.") PatreonMember data,
            @Schema(description = "Optional expanded campaign, user and tier resources.") List<PatreonIncludedResource> included
    ) {
    }

    public record PatreonMember(
            @Schema(description = "Provider member resource ID.") String id,
            @Schema(description = "Provider resource type.", example = "member") String type,
            @Schema(description = "Contribution and membership details.") PatreonMemberAttributes attributes,
            @Schema(description = "References to the user and available tiers.") PatreonRelationships relationships
    ) {
    }

    public record PatreonMemberAttributes(
            @Schema(description = "Total campaign support in minor currency units.") Long campaign_lifetime_support_cents,
            @Schema(description = "Fallback lifetime support in minor currency units.") Long lifetime_support_cents,
            @Schema(description = "Current entitlement in minor currency units.") Long currently_entitled_amount_cents,
            @Schema(description = "Current provider membership status.", example = "active_patron") String patron_status,
            @Schema(description = "Status of the most recent charge.") String last_charge_status,
            @Schema(description = "Time of the most recent charge.") OffsetDateTime last_charge_date,
            @Schema(description = "Membership start time used when no charge date is available.") OffsetDateTime pledge_relationship_start,
            @Schema(description = "Member email when Patreon supplies it.", format = "email") String email
    ) {
    }

    public record PatreonRelationships(
            @Schema(description = "Link to the member's Patreon user.") PatreonUserLink user,
            @Schema(description = "Links to tiers currently available to the member.") PatreonTierLinks currently_entitled_tiers
    ) {
    }

    public record PatreonUserLink(
            @Schema(description = "Identifier and type of the linked user.") PatreonResourceId data
    ) {
    }

    public record PatreonTierLinks(
            @Schema(description = "Identifiers and types of the linked tiers.") List<PatreonResourceId> data
    ) {
    }

    public record PatreonResourceId(
            @Schema(description = "Provider resource identifier.") String id,
            @Schema(description = "Provider resource type.") String type
    ) {
    }

    public record PatreonIncludedResource(
            @Schema(description = "Provider resource identifier.") String id,
            @Schema(description = "Provider resource type, such as user, tier or campaign.") String type,
            @Schema(description = "Relevant details for the given resource type.") PatreonIncludedAttributes attributes
    ) {
    }

    public record PatreonIncludedAttributes(
            @Schema(description = "Related user's email.", format = "email") String email,
            @Schema(description = "Related user's display name.") String full_name,
            @Schema(description = "Related user's avatar URL.", format = "uri") String image_url,
            @Schema(description = "Tier title.") String title,
            @Schema(description = "Campaign currency code.") String currency
    ) {
    }
}
