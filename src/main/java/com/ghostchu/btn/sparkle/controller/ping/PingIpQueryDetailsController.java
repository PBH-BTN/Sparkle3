package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentAccess;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CreateCommentRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.LookupResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.UpdateCommentRequest;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.btn.BtnRouteResolver;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentCountService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryLookupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@BtnApplicationSecurity
@RequestMapping("/ping/queryIp")
@RequiredArgsConstructor
public class PingIpQueryDetailsController extends BasePingController {
    private final BtnRuntimeConfigService config;
    private final IUserService users;
    private final IpQueryLookupService lookupService;
    private final IpQueryCommentService comments;
    private final IpQueryCommentCountService commentCounts;
    private final BtnRouteResolver routeResolver;

    @Operation(
            summary = "Lookup",
            description = "Private swarm data requires an active application owned by an administrator or moderator. Returns the detailed IP lookup for an address or CIDR together with canComment. The publishing flag depends on "
                    + "instance policy, application suspension, and owner eligibility. Send BTN application credentials. For automatic "
                    + "registration or login, when enabled, send the installation ID with the placeholder pair example-app-id and "
                    + "example-app-secret. Legacy credential placements are listed under security. When proof of work is enabled for "
                    + "this capability, obtain a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID and "
                    + "X-BTN-PowSolution headers.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "Detailed lookup results and the application's eligibility to publish comments.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = Lookup.class),
                examples = @ExampleObject(value = """
                    {
                      "canComment": true,
                      "lookup": {
                        "activity": {
                          "bans": {
                            "duration": 604800000,
                            "records": [],
                            "total": 0
                          },
                          "color": "#808080",
                          "label_details": [],
                          "labels": [],
                          "swarms": {
                            "concurrent_download_torrents_count": 0,
                            "concurrent_seeding_torrents_count": 0,
                            "duration": 900000,
                            "records": [],
                            "total": 0
                          },
                          "torrents": {
                            "count": 0,
                            "duration": 604800000
                          },
                          "traffic": {
                            "duration": 604800000,
                            "from_peer_traffic": 0,
                            "share_ratio": 0.0,
                            "to_peer_traffic": 0
                          }
                        },
                        "binaryAddress": "11000000000000000000001000000001",
                        "canonicalCidr": "192.0.2.1/32",
                        "commentAccess": {
                          "hourlyLimit": 10,
                          "maxLength": 2000,
                          "moderationEnabled": true,
                          "publishingEnabled": true,
                          "visible": true
                        },
                        "commentScopes": [
                          {
                            "prefix": 32,
                            "scope": "192.0.2.1/32",
                            "selected": false
                          },
                          {
                            "prefix": 24,
                            "scope": "192.0.2.0/24",
                            "selected": true
                          },
                          {
                            "prefix": 16,
                            "scope": "192.0.0.0/16",
                            "selected": false
                          }
                        ],
                        "commentsCount": 0,
                        "decimalAddress": "3221225985",
                        "defaultCommentPrefix": 24,
                        "defaultCommentScope": "192.0.2.0/24",
                        "expandedAddress": "192.000.002.001",
                        "flags": [
                          "DOCUMENTATION"
                        ],
                        "generatedAt": "2026-01-01T12:00:00Z",
                        "globallyRoutable": false,
                        "input": "192.0.2.1",
                        "ipVersion": 4,
                        "networkAddress": "192.0.2.1",
                        "normalizedAddress": "192.0.2.1",
                        "prefixLength": 32,
                        "rangeEnd": "192.0.2.1",
                        "rangeStart": "192.0.2.1",
                        "reverseDnsName": "1.2.0.192.in-addr.arpa",
                        "totalAddresses": "1"
                      }
                    }
                    """)))
    @ApiResponse(
            responseCode = "400",
            description = "The address or CIDR is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/lookup")
    public Lookup lookup(
            @Parameter(
                name = "query",
                in = ParameterIn.QUERY,
                description = "IPv4 or IPv6 address, or an IPv4 /8–/32 or IPv6 /32–/128 CIDR.",
                required = true,
                schema = @Schema(type = "string"),
                example = "192.0.2.1")
            @RequestParam String query
    )
            throws
            BusinessException {
        Userapp app = authenticate("powCaptcha", false);
        LookupResponse lookup = lookupService.lookup(query, app);
        return new Lookup(lookup, lookup.commentAccess().publishingEnabled() && !app.isSuspended() && eligible(app));
    }

    @Operation(
            summary = "Comments",
            description = "Lists visible comments for the address or CIDR and returns the current comment policy. When comments are hidden, "
                    + "the page is empty. Eligible owners can see their own pending comments. Visible avatars use absolute URLs based on "
                    + "BTN routing. The browser API supplies reply quotes. Send BTN application credentials. For automatic registration "
                    + "or login, when enabled, send the installation ID with the placeholder pair example-app-id and example-app-secret. "
                    + "Legacy credential placements are listed under security. When proof of work is enabled for this capability, obtain "
                    + "a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "A page of visible comments, its normalized scope, and the account's effective comment policy.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = CommentPage.class)))
    @ApiResponse(
            responseCode = "400",
            description = "The supplied comment scope is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/comments")
    public CommentPage comments(
            @Parameter(
                name = "scope",
                in = ParameterIn.QUERY,
                description = "A single address or CIDR. Supported comment prefixes are IPv4 /32, /24, and /16, and IPv6 /64, /60, /56, /52, "
                        + "/50, /48, and /32. A single address or other valid query prefix uses IPv4 /24 or IPv6 /56.",
                required = true,
                schema = @Schema(type = "string"),
                example = "2001:db8::/64")
            @RequestParam String scope,
            @Parameter(
                name = "page",
                in = ParameterIn.QUERY,
                description = "One-based page number. Values below 1 are treated as 1.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "1"),
                example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(
                name = "size",
                in = ParameterIn.QUERY,
                description = "Page size is clamped to the inclusive range 1 to 50.",
                schema = @Schema(type = "integer", format = "int32", maximum = "50", defaultValue = "20"),
                example = "20")
            @RequestParam(defaultValue = "20") int size
    ) throws
            BusinessException {
        Userapp app = authenticate("powCaptcha", false);
        boolean eligibleOwner = eligible(app);
        var result = comments.list(eligibleOwner ? app.getOwner() : -1, scope, page, size, false);
        var access = result.access();
        boolean canPublish = eligibleOwner && !app.isSuspended() && access.publishingEnabled();
        return new CommentPage(withAbsoluteAvatars(result.records()), result.current(), result.size(), result.total(), result.pages(),
                result.scope(), new CommentAccess(access.visible(), canPublish,
                access.moderationEnabled(), access.maxLength(), access.hourlyLimit()));
    }

    @Operation(
            summary = "Create BTN IP lookup and comments entry",
            description = "Publishes a new comment with the application owner's identity. To reply, supply parentId for a visible, approved "
                    + "comment. A reply takes its scope from the parent. Submitted content is reviewed when moderation is enabled. Send "
                    + "BTN application credentials. For automatic registration or login, when enabled, send the installation ID with the "
                    + "placeholder pair example-app-id and example-app-secret. Legacy credential placements are listed under security. "
                    + "When proof of work is enabled for this capability, obtain a new challenge and send its ID and Base64-encoded "
                    + "nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
            parameters = {
                    @Parameter(
                        name = "X-BTN-PowID",
                        in = ParameterIn.HEADER,
                        description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                        schema = @Schema(type = "string"),
                        example = "123e4567-e89b-42d3-a456-426614174000"),
                    @Parameter(
                        name = "X-BTN-PowSolution",
                        in = ParameterIn.HEADER,
                        description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                        schema = @Schema(type = "string"),
                        example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "The new comment with its moderation state and revision.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = CommentView.class)))
    @ApiResponse(
            responseCode = "400",
            description = "The request body, comment scope, or text is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing, the BTN application has been suspended, or the required proof-of-work "
                    + "challenge was missing, invalid, expired, or already solved. Publishing also requires an eligible, active Sparkle "
                    + "account that owns the application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The application could not be authenticated or the parent comment does not exist or is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "409",
            description = "IP comments are currently closed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "422",
            description = "The text was rejected by the content moderation policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "429",
            description = "The application owner reached the configured per-hour comment limit.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @PostMapping("/comments")
    public CommentView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "Scope and comment text with an optional parent comment ID. A single address or CIDR. Supported comment prefixes "
                        + "are IPv4 /32, /24, and /16, and IPv6 /64, /60, /56, /52, /50, /48, and /32. A single address or other valid query "
                        + "prefix uses IPv4 /24 or IPv6 /56.",
                required = true,
                content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = CreateCommentRequest.class),
                examples = @ExampleObject(value = "{\"content\": \"Example observation\",\"scope\": \"2001:db8::/64\"}")))
            @RequestBody CreateCommentRequest body
    )
            throws
            BusinessException {
        long owner = requireEligible(authenticate("powCaptcha", true));
        return withAbsoluteAvatar(comments.create(owner, body, request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @Operation(
            summary = "Update BTN IP lookup and comments",
            description = "Changes the text of a comment owned by the application owner. Supply its last revision to detect concurrent "
                    + "edits. The updated text is reviewed again when moderation is enabled. Send BTN application credentials. For "
                    + "automatic registration or login, when enabled, send the installation ID with the placeholder pair example-app-id "
                    + "and example-app-secret. Legacy credential placements are listed under security. When proof of work is enabled for "
                    + "this capability, obtain a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID and "
                    + "X-BTN-PowSolution headers.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "The updated comment with its new revision and moderation state.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = CommentView.class)))
    @ApiResponse(
            responseCode = "400",
            description = "The request body or replacement text is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing, the BTN application has been suspended, or the required proof-of-work "
                    + "challenge was missing, invalid, expired, or already solved. Publishing also requires an eligible, active Sparkle "
                    + "account that owns the application. Only comments owned by the caller can be changed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The application could not be authenticated or the comment does not exist or was deleted.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "409",
            description = "Comments are closed or the revision changed before the update.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "422",
            description = "The replacement text was rejected by the content moderation policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @PutMapping("/comments/{id}")
    public CommentView update(
            @Parameter(
                name = "id",
                in = ParameterIn.PATH,
                description = "Numeric comment ID returned by a listing or publication.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"),
                example = "123")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "Replacement comment text and optional previous revision.",
                required = true,
                content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = UpdateCommentRequest.class),
                examples = @ExampleObject(value = "{\"content\": \"Updated observation\",\"revision\": 1}")))
            @RequestBody UpdateCommentRequest body
    )
            throws
            BusinessException {
        long owner = requireEligible(authenticate("powCaptcha", true));
        return withAbsoluteAvatar(comments.update(owner, id, body, request.getRemoteAddr(), request.getHeader("User-Agent")));
    }

    @Operation(
            summary = "Delete BTN IP lookup and comments entry",
            description = "Removes a comment owned by the application owner from the discussion. A successful deletion returns no response "
                    + "body. Send BTN application credentials. For automatic registration or login, when enabled, send the installation "
                    + "ID with the placeholder pair example-app-id and example-app-secret. Legacy credential placements are listed under "
                    + "security. When proof of work is enabled for this capability, obtain a new challenge and send its ID and "
                    + "Base64-encoded nonce in the X-BTN-PowID and X-BTN-PowSolution headers.",
            parameters = {
                @Parameter(
                    name = "X-BTN-PowID",
                    in = ParameterIn.HEADER,
                    description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                    schema = @Schema(type = "string"),
                    example = "123e4567-e89b-42d3-a456-426614174000"),
                @Parameter(
                    name = "X-BTN-PowSolution",
                    in = ParameterIn.HEADER,
                    description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                    schema = @Schema(type = "string"),
                    example = "example")
            })
    @ApiResponse(responseCode = "204", description = "Comment removed. No body is returned.", content = @Content)
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing, the BTN application has been suspended, or the required proof-of-work "
                    + "challenge was missing, invalid, expired, or already solved. Publishing also requires an eligible, active Sparkle "
                    + "account that owns the application. Only comments owned by the caller can be changed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The application could not be authenticated or the comment does not exist or was deleted.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "409",
            description = "A concurrent change prevented deletion.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @Parameter(
                name = "id",
                in = ParameterIn.PATH,
                description = "Numeric comment ID returned by a listing or publication.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"),
                example = "123")
            @PathVariable long id
    )
            throws
            BusinessException {
        comments.delete(requireEligible(authenticate("powCaptcha", true)), id);
    }

    @Operation(
            summary = "Count approved comments by IP address",
            description = "Counts approved comments covering each of the supplied individual IPv4 or IPv6 addresses, including comments on "
                    + "containing CIDRs. Returns zeros when comments are hidden. The request limit is applied per application before "
                    + "running the lookup. Send BTN application credentials. For automatic registration or login, when enabled, send the "
                    + "installation ID with the placeholder pair example-app-id and example-app-secret. Legacy credential placements are "
                    + "listed under security. The proof-of-work requirement comes from comment_counts_pow_captcha. When proof of work is "
                    + "enabled for this capability, obtain a new challenge and send its ID and Base64-encoded nonce in the X-BTN-PowID "
                    + "and X-BTN-PowSolution headers.",
            parameters = {
                    @Parameter(
                        name = "X-BTN-PowID",
                        in = ParameterIn.HEADER,
                        description = "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.",
                        schema = @Schema(type = "string"),
                        example = "123e4567-e89b-42d3-a456-426614174000"),
                    @Parameter(
                        name = "X-BTN-PowSolution",
                        in = ParameterIn.HEADER,
                        description = "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.",
                        schema = @Schema(type = "string"),
                        example = "example")
            })
    @ApiResponse(
            responseCode = "200",
            description = "Approved comment counts keyed by the input address spelling.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(type = "object"),
                additionalPropertiesSchema = @Schema(types = "integer", format = "int64", minimum = "0"),
                examples = @ExampleObject(value = "{\"192.0.2.1\": 3,\"2001:db8::1\": 0}")))
    @ApiResponse(
            responseCode = "400",
            description = "The body is invalid, has fewer than one or more than fifty entries, or contains a non-individual IP address.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "403",
            description = "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "404",
            description = "The supplied credentials did not resolve to a BTN application.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "429",
            description = "This application exceeded its configured comment-count rate limit.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @PostMapping("/commentCounts")
    public Map<String, Long> count(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "One to fifty individual addresses. CIDRs and IPv6 zone identifiers are rejected.",
                required = true,
                content = @Content(
                mediaType = "application/json",
                array = @ArraySchema(
                    minItems = 1,
                    maxItems = 50,
                    schema = @Schema(type = "string", description = "Individual IPv4 or IPv6 address.")),
                examples = @ExampleObject(value = "[\"192.0.2.1\",\"2001:db8::1\"]")))
            @RequestBody List<String> ips
    )
            throws
            BusinessException {
        return commentCounts.count(authenticate("commentCountPowCaptcha", false).getId(), ips);
    }

    private List<CommentView> withAbsoluteAvatars(List<CommentView> records) {
        if (records.stream().noneMatch(comment -> comment.authorAvatarUrl() != null)) {
            return records;
        }
        String rootUrl = avatarRootUrl();
        return records.stream()
                .map(comment -> comment.authorAvatarUrl() == null ? comment
                        : comment.withAuthorAvatarUrl(rootUrl + comment.authorAvatarUrl()))
                .toList();
    }

    private CommentView withAbsoluteAvatar(CommentView comment) {
        return comment.authorAvatarUrl() == null ? comment
                : comment.withAuthorAvatarUrl(avatarRootUrl() + comment.authorAvatarUrl());
    }

    private String avatarRootUrl() {
        return routeResolver.resolve(request.getRemoteAddr()).replaceAll("/+$", "");
    }

    private Userapp authenticate(String powSetting, boolean submission)
            throws AccessDeniedException, UserApplicationBannedException,
            UserApplicationNotFoundException, PowCaptchaFailureException {
        if (config.booleanValue("queryIp", powSetting) && !validatePowCaptcha()) {
            throw new PowCaptchaFailureException();
        }
        return submission ? verifyUserApplicationForSubmission(false) : verifyUserApplicationForRead(false);
    }

    private boolean eligible(Userapp app) {
        long owner = app.getOwner();
        if (owner == config.longValue("userappAutoAccount", "holderUid")
                || app.getAppId().startsWith("AUTOACCOUNT-")) {
            return false;
        }
        var user = users.getById(owner);
        return user != null && !user.isSuspended();
    }

    private long requireEligible(Userapp app) throws BusinessException {
        if (!eligible(app)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "This BTN account cannot publish IP comments");
        }
        return app.getOwner();
    }

    public record Lookup(
            @Schema(description = "The detailed address lookup result and current comment policy.") LookupResponse lookup,
            @Schema(description = "Whether the application owner may publish comments under current policy.") boolean canComment
    ) {
    }
}
