package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;

import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.*;

final class OpenApiDebugDetails {
    private record Diagnostic(String summary, String explanation) {
    }

    private static final Map<String, Diagnostic> TASKS = Map.ofEntries(
            Map.entry("/debug/analyse/executeAnalyseBtnBypass", new Diagnostic(
                    "Regenerate BTN bypass rules", "Runs the BTN bypass analysis against the current eligible application addresses.")),
            Map.entry("/debug/analyse/executeAnalyseConcurrentDownload", new Diagnostic(
                    "Run concurrent download rule analysis", "Runs the analysis that generates BTN rules for excessive concurrent download activity.")),
            Map.entry("/debug/analyse/executeAnalyseOverDownload", new Diagnostic(
                    "Run over-download rule analysis", "Runs the analysis that generates BTN rules for peers whose downloads exceed the configured limits.")),
            Map.entry("/debug/analyse/executeAnalyseUnTrustVote", new Diagnostic(
                    "Run untrusted-peer vote analysis", "Runs the analysis that generates BTN rules using recent qualifying ban reports and votes.")),
            Map.entry("/debug/banHistory/executeRefreshDistinctModuleNamesCacheCron", new Diagnostic(
                    "Refresh ban history filter options", "Rebuilds the cached list of distinct ban module names used in the ban history filters.")),
            Map.entry("/debug/githubSync/executeScheduleSyncCron", new Diagnostic(
                    "Run scheduled GitHub rule synchronization", "Invokes the scheduled synchronization for configured GitHub rule sources.")),
            Map.entry("/debug/statisticsRefresh/executeBanCountRefreshCron", new Diagnostic(
                    "Refresh the cached ban counts", "Recalculates the ban totals used by the homepage.")),
            Map.entry("/debug/statisticsRefresh/executeSwarmTrackerRefreshCron", new Diagnostic(
                    "Refresh the cached swarm counts", "Recalculates the swarm observations totals used by the homepage.")),
            Map.entry("/debug/statisticsRefresh/executeUserAppleRefreshCron", new Diagnostic(
                    "Refresh the cached BTN application counts", "Recalculates the application totals used by the homepage.")),
            Map.entry("/debug/statisticsRefresh/executeTorrentUpdate", new Diagnostic(
                    "Refresh the cached torrent count", "Recalculates the current torrent count for site statistics.")),
            Map.entry("/debug/swarmTracker/executeDataRetentionCleanup", new Diagnostic(
                    "Run swarm data retention cleanup", "Invokes the cleanup of old swarm observations according to the instance's retention settings.")),
            Map.entry("/debug/userappsHeartbeat/executeDeleteOldData", new Diagnostic(
                    "Run BTN heartbeat retention cleanup", "Invokes the cleanup of heartbeat records older than the configured retention period.")),
            Map.entry("/debug/userappsHeartbeat/executeUserIpWarningService", new Diagnostic(
                    "Run BTN application IP warning scan", "Invokes the scan for application IP activity that meets the instance's warning criteria. "
                    + "Configured recipients may receive notifications.")));

    private OpenApiDebugDetails() {
    }

    static void customize(String path, HttpMethod method, Operation operation) {
        operation.setTags(List.of("Administrator diagnostics"));
        operation.getResponses().addApiResponse("302", redirect(
                isUnsafe(method)
                ? "A browser request with failed CSRF validation or a caller without administrator access is redirected to the homepage. Anonymous callers may be redirected to login."
                : "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage."));
        if (TASKS.containsKey(path)) {
            Diagnostic task = TASKS.get(path);
            describe(operation, task.summary(), task.explanation());
            documentBody(operation, method, "Acknowledges completion of the diagnostic invocation.",
                    new StringSchema().example("OK!"));
            return;
        }
        switch (path) {
            case "/debug/myip" -> {
                describe(operation, "Read the caller's observed address", "Returns the source IPv4 or IPv6 address observed by Sparkle after its request forwarding configuration.");
                documentBody(operation, method, "The server-observed source address as plain text.", new StringSchema().example("192.0.2.1"));
            }
            case "/debug/userSwarmStatistic/perUser/{uid}" -> {
                describe(operation, "Calculate diagnostic swarm statistics for a user",
                        "Calculates the requested account's swarm statistics over the preceding seven days and prints the diagnostic result.");
                if (operation.getParameters() != null) {
                    operation.getParameters().stream().filter(parameter -> "uid".equals(parameter.getName()))
                            .forEach(parameter -> parameter.setDescription("Numeric Sparkle account ID used for the calculation."));
                }
                documentBody(operation, method, "Plain-text diagnostic lines with the account ID and the computed result.", new StringSchema());
            }
            case "/debug/userSwarmStatistic/executeCronUserSwarmStatisticsUpdate" -> {
                describe(operation, "Start a swarm statistics refresh",
                        "Requests a background refresh of stored user swarm statistics. The response reports whether the refresh started or was already in progress.");
                documentBody(operation, method, "Refresh dispatch outcome.",
                        new StringSchema()._enum(List.of("SWARM STATISTICS REFRESH STARTED", "REFRESH ALREADY RUNNING"))
                                .example("SWARM STATISTICS REFRESH STARTED"));
            }
            default -> {
                // A documented MVC response remains available for new diagnostic routes.
            }
        }
    }

    private static void describe(Operation operation, String summary, String explanation) {
        operation.setSummary(summary);
        operation.setDescription(explanation + " Requires an administrator.");
    }

    private static void documentBody(Operation operation, HttpMethod method, String description, Schema<String> schema) {
        if (method == HttpMethod.HEAD) {
            operation.getResponses().addApiResponse("200", new ApiResponse().description(description + " HEAD returns no body."));
            return;
        }
        operation.getResponses().addApiResponse("200", response(description, TEXT, schema));
    }
}
