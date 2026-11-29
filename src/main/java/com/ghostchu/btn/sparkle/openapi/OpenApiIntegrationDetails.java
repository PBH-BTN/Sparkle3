package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.*;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.*;

final class OpenApiIntegrationDetails {
    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String EXAMPLE_TIMESTAMP = "2026-01-01T12:00:00Z";
    private static final int WEBHOOK_LIMIT = 1_048_576;

    private OpenApiIntegrationDetails() {
    }

    static void flarum(OpenAPI document, Operation operation) {
        operation.setDescription("Resolves the supplied GitHub account ID to a Sparkle account for the configured Flarum instance. "
                + "An unbound account is a successful lookup with bound=false and no account data. Bound responses respect display-name moderation and privacy, "
                + "the visibility of points, and whether traffic statistics are enabled. Account IDs and byte totals are decimal strings.");
        removeParameter(operation, "header", "X-Sparkle-Token");
        parameter(operation, "githubUid").setDescription("Numeric GitHub account ID, one to thirty-two digits. Use the ID assigned by GitHub.");
        parameter(operation, "githubUid").setSchema(new StringSchema().pattern("^[0-9]{1,32}$"));
        parameter(operation, "githubUid").setExample("12345678");
        describeFields(document, UserDataResponse.class, Map.of(
                "bound", "Whether the GitHub account is linked to an existing Sparkle account.",
                "githubUid", "Normalized numeric GitHub account ID as a string.",
                "btnUserId", "Sparkle account ID as a decimal string when bound.",
                "basicInfo", "Bound account details with its current visibility applied.",
                "traffic7d", "Statistics for the server-configured window. The wire field name is retained for compatibility.",
                "points", "Current point balance, present when the account publishes its points.",
                "rankings", "Traffic and points rankings where available under the account's visibility and instance settings.",
                "privacy", "The account's settings relevant to displaying this response.",
                "generatedAt", "Time Sparkle prepared the response."));
        describeFields(document, BasicInfo.class, Map.of(
                "id", "Sparkle account ID as a decimal string.",
                "nickname", "Visible or blurred display name according to moderation and privacy, or null when hidden.",
                "registeredAt", "When the account registered with Sparkle.",
                "banned", "Whether the Sparkle account is currently suspended."));
        describeFields(document, Traffic7d.class, Map.of(
                "enabled", "Whether the instance publishes swarm traffic statistics.",
                "windowDays", "Current server-configured traffic window in days.",
                "sentTrafficSelfReport", "Total sent bytes reported by the user's application.",
                "receivedTrafficSelfReport", "Total received bytes reported by the user's application.",
                "sentTrafficOtherAck", "Sent bytes confirmed by other BTN participants.",
                "receivedTrafficOtherAck", "Received bytes confirmed by other BTN participants.",
                "lastUpdatedAt", "When the stored traffic record was last refreshed, or null when unavailable."));
        describeFields(document, Rankings.class, Map.of("traffic", "Published traffic ranking when available.",
                "points", "Published point ranking when the account makes points visible."));
        describeFields(document, Points.class, Map.of("balanceBytes", "Current balance in bytes, as a decimal string."));
        describeFields(document, PointsRanking.class, Map.of("rank", "One-based place in the points ranking.",
                "balanceBytes", "Current balance in bytes, as a decimal string."));
        describeFields(document, TrafficRanking.class, Map.of("rank", "One-based place in the traffic ranking.",
                "sentTrafficSelfReport", "Reported sent bytes for the ranking window, as a decimal string.",
                "receivedTrafficSelfReport", "Reported received bytes for the ranking window, as a decimal string.",
                "sentTrafficOtherAck", "Confirmed sent bytes for the ranking window, as a decimal string.",
                "receivedTrafficOtherAck", "Confirmed received bytes for the ranking window, as a decimal string."));
        describeFields(document, Privacy.class, Map.of("pointsVisible", "Whether the receiver may display points for this user."));
        allowNull(document, UserDataResponse.class, "btnUserId", "basicInfo", "traffic7d", "points", "rankings", "privacy");
        allowNull(document, BasicInfo.class, "nickname");
        allowNull(document, Traffic7d.class, "lastUpdatedAt");
        allowNull(document, Rankings.class, "traffic", "points");
        allowNull(document, PointsRanking.class, "rank");
        var response = operation.getResponses().get("200");
        response.setDescription("Linked account data or an explicit successful unbound result.");
        var media = response.getContent().get(JSON);
        var unbound = new LinkedHashMap<String, Object>();
        unbound.put("bound", false);
        unbound.put("githubUid", "12345678");
        for (String name : List.of("btnUserId", "basicInfo", "traffic7d", "points", "rankings", "privacy")) {
            unbound.put(name, null);
        }
        unbound.put("generatedAt", EXAMPLE_TIMESTAMP);
        media.addExamples("unbound", new Example().summary("No Sparkle account bound to this GitHub ID").value(unbound));
        error(operation, "400", "The GitHub account ID must contain one to thirty-two digits after trimming.");
        error(operation, "401", "The X-Sparkle-Token header is missing or does not match the configured Flarum token.");
        error(operation, "503", "The Flarum token has not been configured on this instance.");
    }

    static void membershipWebhook(Operation operation) {
        operation.setDescription("Receives provider-native events and updates the membership transaction ledger. "
                + "Patreon sends JSON:API and the X-Patreon-Signature HMAC-MD5 signature of the original JSON text. "
                + "Ko-fi normally sends a form field named data containing a JSON event. It can also send the event as the JSON body. "
                + "Ko-fi uses verification_token from the event, with X-Sparkle-Token as the fallback. "
                + "The JSON text is limited to 1,048,576 characters. A valid Patreon event without a qualifying member is acknowledged with zero records.");
        removeParameter(operation, "header", "X-Sparkle-Token");
        removeParameter(operation, "header", "X-Patreon-Signature");
        removeParameter(operation, "query", "data");
        var provider = parameter(operation, "provider");
        provider.setDescription("Case-insensitive webhook provider key. Patreon accepts JSON. Ko-fi accepts JSON or a URL-encoded form.");
        provider.setSchema(new StringSchema()._enum(List.of("patreon", "kofi")));
        var formData = new StringSchema().description("JSON-encoded Ko-fi event with the same fields as the Ko-fi JSON request.");
        formData.setMaxLength(WEBHOOK_LIMIT);
        var form = new ObjectSchema().required(List.of("data")).addProperty("data", formData);
        var json = new MediaType().schema(new ComposedSchema().anyOf(List.of(patreonSchema(), kofiSchema())));
        var patreonExample = Map.of("data", Map.of("id", "member-123", "type", "member", "attributes",
                Map.of("currently_entitled_amount_cents", 500, "patron_status", "active_patron")),
                "included", List.of(Map.of("type", "campaign", "id", "campaign-123", "attributes", Map.of("currency", "USD"))));
        var kofiExample = Map.of("verification_token", "example-placeholder", "type", "Donation",
                "kofi_transaction_id", "transaction-123", "timestamp", EXAMPLE_TIMESTAMP, "amount", "5.00",
                "currency", "USD", "from_name", "Example supporter", "email", "supporter@example.test");
        json.addExamples("patreon", new Example().summary("Patreon member event").value(patreonExample));
        json.addExamples("kofi", new Example().summary("Ko-fi donation event sent as JSON").value(kofiExample));
        var formMedia = new MediaType().schema(form).example(Map.of("data", """
                {"verification_token":"example-placeholder","type":"Donation","kofi_transaction_id":"transaction-123","amount":"5.00","currency":"USD"}"""));
        operation.setRequestBody(new RequestBody().required(true).description("Provider event using the provider's supported content type.")
                .content(new io.swagger.v3.oas.models.media.Content().addMediaType(JSON, json).addMediaType(FORM, formMedia)));
        var acknowledgement = response("The event was accepted. The records count may be zero.", JSON, new ObjectSchema()
                .required(List.of("accepted", "records"))
                .addProperty("accepted", new BooleanSchema().description("True after successful provider verification and processing."))
                .addProperty("records", new IntegerSchema().description("Number of transaction ledger records ingested.")));
        acknowledgement.getContent().get(JSON).setExample(Map.of("accepted", true, "records", 1));
        operation.getResponses().addApiResponse("200", acknowledgement);
        error(operation, "400", "The provider is unsupported, the JSON is missing, malformed, or too long, or the Ko-fi transaction ID is absent.");
        error(operation, "401", "The provider signature or verification token is missing or invalid.");
        error(operation, "503", "The provider integration or webhook credential is not configured.");
    }

    private static ObjectSchema patreonSchema() {
        var user = resourceId("Patreon user resource linked to the member.");
        var tier = resourceId("Patreon tier resource currently available to the member.");
        var memberAttributes = new ObjectSchema()
                .addProperty("campaign_lifetime_support_cents", new IntegerSchema().format("int64").description("Total campaign contribution in minor currency units."))
                .addProperty("lifetime_support_cents", new IntegerSchema().format("int64").description("Fallback lifetime support amount in minor units."))
                .addProperty("currently_entitled_amount_cents", new IntegerSchema().format("int64").description("Current entitlement amount in minor units."))
                .addProperty("patron_status", new StringSchema().description("Provider status of this patron, such as active_patron."))
                .addProperty("last_charge_status", new StringSchema().description("Status of the most recent charge."))
                .addProperty("last_charge_date", new StringSchema().format("date-time").description("Time of the most recent charge."))
                .addProperty("pledge_relationship_start", new StringSchema().format("date-time").description("Membership start time used when charge time is absent."))
                .addProperty("email", new StringSchema().format("email").description("Member email when Patreon supplies it."));
        var member = new ObjectSchema().addProperty("id", new StringSchema().description("Patreon member resource ID."))
                .addProperty("type", new StringSchema().description("Patreon resource type. Sparkle processes member events."))
                .addProperty("attributes", memberAttributes)
                .addProperty("relationships", new ObjectSchema()
                        .addProperty("user", new ObjectSchema().addProperty("data", user))
                        .addProperty("currently_entitled_tiers", new ObjectSchema().addProperty("data", new ArraySchema().items(tier))));
        var included = resourceId("Related user, tier, or campaign resource referenced by the member.")
                .addProperty("attributes", new ObjectSchema()
                        .addProperty("email", new StringSchema().format("email").description("Related user's email, when available."))
                        .addProperty("full_name", new StringSchema().description("Related user's display name."))
                        .addProperty("image_url", new StringSchema().format("uri").description("Related user's avatar URL."))
                        .addProperty("title", new StringSchema().description("Related tier's title."))
                        .addProperty("currency", new StringSchema().description("Related campaign's currency code.")));
        var envelope = new ObjectSchema();
        envelope.description("Patreon JSON:API webhook event.");
        envelope.addProperty("data", member);
        envelope.addProperty("included", new ArraySchema().items(included)
                .description("Optional linked resources that provide user details, tier titles, and campaign currency."));
        return envelope;
    }

    private static ObjectSchema resourceId(String description) {
        var resource = new ObjectSchema();
        resource.description(description);
        resource.addProperty("type", new StringSchema().description("Patreon resource type."));
        resource.addProperty("id", new StringSchema().description("Patreon resource ID."));
        return resource;
    }

    private static ObjectSchema kofiSchema() {
        var shopItem = new ObjectSchema()
                .addProperty("direct_link_code", new StringSchema().description("Shop item code."))
                .addProperty("variation_name", new StringSchema().description("Selected shop item variation."));
        var event = new ObjectSchema();
        event.description("Ko-fi payment event. Supply kofi_transaction_id or message_id.");
        event.addProperty("verification_token", new StringSchema().description("Ko-fi token used in preference to X-Sparkle-Token."));
        event.addProperty("type", new StringSchema().description("Ko-fi event type, such as Donation, Subscription, Shop Order, or Commission."));
        event.addProperty("kofi_transaction_id", new StringSchema().description("Preferred unique transaction ID."));
        event.addProperty("message_id", new StringSchema().description("Unique event ID used when transaction ID is absent."));
        event.addProperty("timestamp", new StringSchema().format("date-time").description("Provider event date and time."));
        event.addProperty("amount", new ComposedSchema().anyOf(List.of(new StringSchema(), new NumberSchema())).description("Payment amount."));
        event.addProperty("currency", new StringSchema().description("Payment currency code. Defaults to the configured provider currency when absent."));
        event.addProperty("from_name", new StringSchema().description("Name entered by the sender."));
        event.addProperty("email", new StringSchema().format("email").description("Preferred sender email, when supplied."));
        event.addProperty("from_email", new StringSchema().format("email").description("Alternative sender email field."));
        event.addProperty("fromEmail", new StringSchema().format("email").description("Alternative sender email field from older payloads."));
        event.addProperty("is_subscription_payment", new BooleanSchema().description("Whether the event is a recurring subscription payment."));
        event.addProperty("tier_name", new StringSchema().description("Subscription tier name, when supplied."));
        event.addProperty("shop_items", new ArraySchema().items(shopItem).description("Items included in a shop order."));
        return event;
    }

    private static void allowNull(OpenAPI document, Class<?> type, String... names) {
        Schema<?> schema = schemaFor(document, type);
        if (schema == null || schema.getProperties() == null) {
            return;
        }
        for (String name : names) {
            Schema<?> field = schema.getProperties().get(name);
            if (field != null) {
                var optional = new ComposedSchema().anyOf(List.of(field, new Schema<>().types(Set.of("null"))));
                optional.setDescription(field.getDescription());
                schema.getProperties().put(name, optional);
            }
        }
    }

    private static void describeFields(OpenAPI document, Class<?> type, Map<String, String> descriptions) {
        Schema<?> schema = schemaFor(document, type);
        if (schema == null || schema.getProperties() == null) {
            return;
        }
        descriptions.forEach((name, description) -> {
            Schema<?> field = schema.getProperties().get(name);
            if (field != null) {
                field.setDescription(description);
            }
        });
    }

    private static Schema<?> schemaFor(OpenAPI document, Class<?> type) {
        return document.getComponents().getSchemas().get(type.getName().replace('$', '.'));
    }

    private static io.swagger.v3.oas.models.parameters.Parameter parameter(Operation operation, String name) {
        return operation.getParameters().stream().filter(p -> name.equals(p.getName())).findFirst().orElseThrow();
    }

    private static void removeParameter(Operation operation, String location, String name) {
        if (operation.getParameters() != null) {
            operation.getParameters().removeIf(parameter -> location.equals(parameter.getIn()) && name.equals(parameter.getName()));
        }
    }

    private static void error(Operation operation, String code, String description) {
        addError(operation, code, description);
        operation.getResponses().get(code).setDescription(description);
    }
}
