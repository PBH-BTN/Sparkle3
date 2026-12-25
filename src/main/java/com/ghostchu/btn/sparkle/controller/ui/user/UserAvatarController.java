package com.ghostchu.btn.sparkle.controller.ui.user;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserRel;
import com.ghostchu.btn.sparkle.mapper.UserRelMapper;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.BlurredAvatarDiskCache;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.util.ImageBlurUtil;
import com.google.common.hash.Hashing;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.WebRequest;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;

@Slf4j
@RestController
public class UserAvatarController {
    private static final CacheControl AVATAR_CACHE_CONTROL =
            CacheControl.noCache().cachePrivate();
    private static final String ANONYMOUS_AVATAR = "/img/anonymous-user.png";
    private static final String GITHUB_AVATAR_PREFIX = "https://avatars.githubusercontent.com/u/";
    private static final String GITHUB_AVATAR_SUFFIX = "?v=4";
    private static final RestTemplate REST_TEMPLATE = new RestTemplate();
    private static final int GENERATION_LOCK_COUNT = 64;

    private final IUserService userService;
    private final BlurredAvatarDiskCache blurredAvatarDiskCache;
    private final UserPrivacyService privacyService;
    private final UserRelMapper userRelMapper;
    private final Object[] generationLocks = new Object[GENERATION_LOCK_COUNT];

    public UserAvatarController(
            IUserService userService,
            BlurredAvatarDiskCache blurredAvatarDiskCache,
            UserPrivacyService privacyService,
            UserRelMapper userRelMapper
    ) {
        this.userService = userService;
        this.blurredAvatarDiskCache = blurredAvatarDiskCache;
        this.privacyService = privacyService;
        this.userRelMapper = userRelMapper;
        for (int index = 0; index < generationLocks.length; index++) {
            generationLocks[index] = new Object();
        }
    }

    @NotNull
    @Operation(
            summary = "Resolve a user's visible avatar",
            description = "Returns the avatar allowed by the target account's visibility settings. Viewing your own account redirects to its "
                    + "original avatar. Other accounts may receive a redirect to the original avatar or anonymous placeholder, or a JPEG "
                    + "blurred by Sparkle. Conditional requests can reuse a cached blurred image.",
            parameters = {
                @Parameter(
                    name = "If-None-Match",
                    in = ParameterIn.HEADER,
                    description = "Previously received avatar ETag.",
                    schema = @Schema(type = "string"),
                    example = "\"example-avatar-etag\"")
            })
    @ApiResponse(
            responseCode = "200",
            description = "A blurred JPEG when the user's privacy settings allow it.",
            content = @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"),
                    examples = @ExampleObject(name = "binaryBody", summary = "Sample binary body",
                            description = "This data URL carries a sample JPEG. The endpoint sends the raw bytes.",
                            externalValue = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aH"
                                    + "BwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAAAP/EABQQAQAAA"
                                    + "AAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AP//Z")),
            headers = {
              @Header(
                name = "Cache-Control",
                description = "A cached blurred avatar requires private revalidation.",
                schema = @Schema(type = "string", example = "no-cache, private")),
              @Header(
                name = "ETag",
                description = "Strong validator for the blurred image.",
                schema = @Schema(type = "string", example = "\"example-avatar-etag\""))
            })
    @ApiResponse(
            responseCode = "302",
            description = "Redirects to the visible original avatar, anonymous placeholder, or login page.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference", example = "/img/anonymous-user.png")))
    @ApiResponse(
            responseCode = "304",
            description = "The cached blurred avatar is current. No body is returned.",
            content = @Content,
            headers = {
              @Header(
                name = "Cache-Control",
                description = "A cached blurred avatar requires private revalidation.",
                schema = @Schema(type = "string", example = "no-cache, private")),
              @Header(
                name = "ETag",
                description = "Strong validator for the blurred image.",
                schema = @Schema(type = "string", example = "\"example-avatar-etag\""))
            })
    @ApiResponse(responseCode = "404", description = "The account was not found.", content = @Content)
    @GetMapping("/user/avatar/{uid}")
    public ResponseEntity<?> proxyUserAvatar(
            @AuthenticationPrincipal SparkleUserDetails userDetails,
            @Parameter(
                name = "uid",
                in = ParameterIn.PATH,
                description = "Sparkle account identifier.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"),
                example = "1")
            @PathVariable("uid") Long userId,
            WebRequest webRequest
    ) throws IOException {
        if (userId == null) {
            return ResponseEntity.badRequest().build();
        }
        User user = userService.getById(userId);
        if (user == null) {
            return ResponseEntity.notFound().build();
        }
        if (userDetails.getUserId().longValue() == userId) {
            return redirectTo(resolveAvatarUrl(user)); // 自己永远使用原始头像
        }
        if (!user.isAvatarPubliclyVisible()) {
            return redirectTo(ANONYMOUS_AVATAR);
        }
        UserPrivacySettings privacy = privacyService.get(userId);
        try {
            if (privacy.allowsOriginalAvatar()) {
                return redirectTo(resolveAvatarUrl(user));
            } else if (privacy.allowsBlurredAvatar()) {
                return handleBlurAvatar(user, webRequest);
            } else {
                return redirectTo(ANONYMOUS_AVATAR);
            }
        }catch (Exception e){
            log.warn("Unable to proxy avatar for userId {}, redirecting to anonymous avatar. Error: {}", userId, e.getMessage());
            return redirectTo(ANONYMOUS_AVATAR);
        }
    }

    private @NotNull String resolveAvatarUrl(User user) {
        String raw = user.getAvatar();
        if (raw != null && !raw.isBlank()) {
            String trimmed = raw.trim();
            try {
                if (URI.create(trimmed).isAbsolute()) {
                    return trimmed;
                }
            } catch (IllegalArgumentException ignored) {
                // Fall through to GitHub avatar resolution when the stored value is not a valid URI.
            }
        }
        UserRel githubRel = userRelMapper.selectOne(
                new QueryWrapper<UserRel>()
                        .eq("bind_user_id", user.getId())
                        .eq("platform", "github")
                        .last("LIMIT 1")
        );
        if (githubRel != null
                && githubRel.getPlatformUserId() != null
                && !githubRel.getPlatformUserId().isBlank()) {
            return GITHUB_AVATAR_PREFIX + githubRel.getPlatformUserId().trim() + GITHUB_AVATAR_SUFFIX;
        }
        return ANONYMOUS_AVATAR;
    }

    private @NotNull ResponseEntity<?> handleBlurAvatar(User user, WebRequest webRequest)
            throws IOException {
        String avatarUrl = resolveAvatarUrl(user);
        if (ANONYMOUS_AVATAR.equals(avatarUrl)) {
            return redirectTo(ANONYMOUS_AVATAR);
        }
        byte[] avatarData = blurredAvatarDiskCache.get(user.getId(), avatarUrl);
        if (avatarData != null) {
            return avatarResponse(avatarData, webRequest);
        }

        Object generationLock = generationLocks[
                Math.floorMod(Long.hashCode(user.getId()), generationLocks.length)
        ];
        synchronized (generationLock) {
            avatarData = blurredAvatarDiskCache.get(user.getId(), avatarUrl);
            if (avatarData == null) {
                avatarData = generateBlurredAvatar(user, avatarUrl);
                blurredAvatarDiskCache.put(user.getId(), avatarUrl, avatarData);
            }
        }
        return avatarResponse(avatarData, webRequest);
    }

    private byte[] generateBlurredAvatar(User user, String avatarUrl) throws IOException {
        ResponseEntity<byte @NotNull []> response =
                REST_TEMPLATE.getForEntity(avatarUrl, byte[].class);
        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new IOException("Unable to retrieve user avatar for userId "
                    + user.getId() + ". HTTP Status: " + response.getStatusCode());
        }
        try (InputStream is = new ByteArrayInputStream(response.getBody())) {
            BufferedImage bufferedImage = ImageIO.read(is);
            if (bufferedImage == null) {
                throw new IOException("Unsupported avatar image for userId " + user.getId());
            }
            BufferedImage blurredImage = ImageBlurUtil.blur(bufferedImage, 20);
            try (ByteArrayOutputStream os = new ByteArrayOutputStream()) {
                ImageIO.write(blurredImage, "jpeg", os);
                return os.toByteArray();
            }
        }
    }

    private ResponseEntity<byte[]> avatarResponse(byte[] avatarData, WebRequest webRequest) {
        String etag = "\"" + Hashing.sha256().hashBytes(avatarData) + "\"";
        if (webRequest.checkNotModified(etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .eTag(etag)
                    .cacheControl(AVATAR_CACHE_CONTROL)
                    .build();
        }
        return ResponseEntity.ok()
                .eTag(etag)
                .cacheControl(AVATAR_CACHE_CONTROL)
                .contentType(MediaType.IMAGE_JPEG)
                .body(avatarData);
    }

    private @NotNull ResponseEntity<?> redirectTo(@NotNull String url) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url)).build();
    }
}
