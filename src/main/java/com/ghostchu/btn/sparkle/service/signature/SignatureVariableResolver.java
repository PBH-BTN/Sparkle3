package com.ghostchu.btn.sparkle.service.signature;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.VisitorView;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.LifetimeTraffic;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserRel;
import com.ghostchu.btn.sparkle.mapper.UserRelMapper;
import com.ghostchu.btn.sparkle.service.BlurredAvatarDiskCache;
import com.ghostchu.btn.sparkle.service.FooterVisitorService;
import com.ghostchu.btn.sparkle.service.UserCareerService;
import com.ghostchu.btn.sparkle.service.UserCareerService.CareerView;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.UserPublicProfileService;
import com.ghostchu.btn.sparkle.util.ImageBlurUtil;
import com.ghostchu.btn.sparkle.util.UnitConverter;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SignatureVariableResolver {
    private static final String GITHUB_AVATAR_PREFIX = "https://avatars.githubusercontent.com/u/";
    private static final String GITHUB_AVATAR_SUFFIX = "?v=4";
    private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    private static final String FALLBACK_AVATAR_DATA_URI =
            "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(
                    ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\">"
                            + "<rect width=\"64\" height=\"64\" rx=\"32\" fill=\"#334155\"/>"
                            + "<circle cx=\"32\" cy=\"24\" r=\"11\" fill=\"#94a3b8\"/>"
                            + "<path d=\"M14 54c2-11 10-17 18-17s16 6 18 17\" fill=\"#94a3b8\"/></svg>")
                            .getBytes(StandardCharsets.UTF_8));

    private static final HttpClient AVATAR_HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final SignatureVariableRegistry registry;
    private final UserPublicProfileService publicProfiles;
    private final UserCareerService careerService;
    private final FooterVisitorService footerVisitorService;
    private final IPDBManager ipdbManager;
    private final BlurredAvatarDiskCache blurredAvatarDiskCache;
    private final UserRelMapper userRelMapper;

    public String privacyFingerprint(User user, UserPrivacySettings privacy) {
        String raw = String.join("|",
                String.valueOf(user.getNicknameModerationStatus()),
                String.valueOf(user.getAvatarModerationStatus()),
                String.valueOf(privacy.avatarVisibility()),
                String.valueOf(privacy.usernameVisibility()),
                String.valueOf(privacy.pointsVisibility()),
                String.valueOf(privacy.lifetimeTrafficVisibility()));
        return sha256Short(raw);
    }

    public Map<String, ResolvedSlotValue> resolveSlots(
            User target,
            UserPrivacySettings privacy,
            Map<String, String> bindings,
            CardStatsSnapshot stats,
            @Nullable HttpServletRequest request,
            boolean includePreviewVisitorFallback
    ) {
        if (bindings == null || bindings.isEmpty()) {
            return Map.of();
        }
        boolean needsCareer = bindings.values().stream()
                .map(k -> registry.find(k).orElse(null))
                .anyMatch(d -> d != null && d.category() == SignatureVariableCategory.CAREER);
        CareerView career = null;
        if (needsCareer && privacy.lifetimeTrafficVisibility() == LifetimeTrafficVisibility.SHOW) {
            try {
                // Pass target.getId() because we already gated on lifetimeTrafficVisibility == SHOW above.
                career = careerService.read(target.getId(), target.getId());
            } catch (Exception ex) {
                log.debug("Failed to load career metrics for signature uid={}: {}", target.getId(), ex.getMessage());
            }
        }

        VisitorContext visitor = null;
        if (registry.usesVisitorVariables(bindings.values())) {
            visitor = request != null
                    ? extractVisitor(request)
                    : (includePreviewVisitorFallback ? sampleVisitor() : emptyVisitor());
        }

        String avatarDataUri = null;
        Map<String, ResolvedSlotValue> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : bindings.entrySet()) {
            String slotKey = entry.getKey();
            SignatureVariableDefinition def = registry.find(entry.getValue()).orElse(null);
            if (def == null) {
                continue;
            }
            if ("user.avatar".equals(def.key()) && avatarDataUri == null) {
                avatarDataUri = resolveAvatarDataUri(target, privacy);
            }
            result.put(slotKey, resolveOne(def, target, privacy, career, visitor, stats, avatarDataUri));
        }
        return result;
    }

    public Map<String, ResolvedSlotValue> resolveSampleSlots(
            java.util.List<SignatureSlotSchema> slots
    ) {
        Map<String, ResolvedSlotValue> result = new LinkedHashMap<>();
        for (SignatureSlotSchema slot : slots) {
            if (slot.defaultVariable() == null || slot.defaultVariable().isBlank()) {
                continue;
            }
            SignatureVariableDefinition def = registry.find(slot.defaultVariable()).orElse(null);
            if (def == null) {
                continue;
            }
            if (def.type() == SignatureVariableType.IMAGE) {
                result.put(slot.slotKey(), new ResolvedSlotValue(
                        def.key(), def.type().name(), FALLBACK_AVATAR_DATA_URI, FALLBACK_AVATAR_DATA_URI, false));
            } else {
                String raw = def.sampleValue();
                result.put(slot.slotKey(), new ResolvedSlotValue(
                        def.key(), def.type().name(), raw, formatDisplay(def.type(), raw), false));
            }
        }
        return result;
    }

    private ResolvedSlotValue resolveOne(
            SignatureVariableDefinition def,
            User target,
            UserPrivacySettings privacy,
            @Nullable CareerView career,
            @Nullable VisitorContext visitor,
            CardStatsSnapshot stats,
            @Nullable String avatarDataUri
    ) {
        return switch (def.key()) {
            case "user.nickname" -> {
                String nick = publicProfiles.publicNickname(target);
                if (nick == null) {
                    yield hidden(def);
                }
                boolean blurred = !privacy.allowsFullUsername();
                yield new ResolvedSlotValue(def.key(), def.type().name(), nick, nick, blurred);
            }
            case "user.avatar" -> {
                String uri = avatarDataUri == null ? FALLBACK_AVATAR_DATA_URI : avatarDataUri;
                boolean hidden = !target.isAvatarPubliclyVisible() || privacy.hidesAvatar();
                yield new ResolvedSlotValue(def.key(), def.type().name(), uri, uri, hidden);
            }
            case "user.uid" -> {
                String uid = String.valueOf(target.getId());
                yield new ResolvedSlotValue(def.key(), def.type().name(), uid, "#" + uid, false);
            }
            case "user.scoreBytes" -> {
                if (!privacy.showsPoints()) yield hidden(def);
                long bytes = target.getScoreBytes() == null ? 0L : target.getScoreBytes();
                String raw = Long.toString(bytes);
                yield new ResolvedSlotValue(def.key(), def.type().name(), raw, UnitConverter.autoUnit(bytes), false);
            }
            case "career.ban", "career.banRecent", "career.feature", "career.featureRecent",
                 "career.swarm", "career.swarmRecent", "career.observation", "career.observationRecent",
                 "career.days" -> {
                if (privacy.lifetimeTrafficVisibility() != LifetimeTrafficVisibility.SHOW || career == null) {
                    yield hidden(def);
                }
                String metricKey = def.key().substring("career.".length());
                String raw = career.metrics().getOrDefault(metricKey, "0");
                yield new ResolvedSlotValue(def.key(), def.type().name(), raw, formatNumberString(raw), false);
            }
            case "career.seeding", "career.downloading" -> {
                if (privacy.lifetimeTrafficVisibility() != LifetimeTrafficVisibility.SHOW || career == null) {
                    yield hidden(def);
                }
                String metricKey = def.key().substring("career.".length());
                String raw = career.metrics().getOrDefault(metricKey, "0");
                yield new ResolvedSlotValue(def.key(), def.type().name(), raw, formatDurationSeconds(raw), false);
            }
            case "career.sentTrafficSelfReport", "career.receivedTrafficSelfReport",
                 "career.sentTrafficOtherAck", "career.receivedTrafficOtherAck" -> {
                if (privacy.lifetimeTrafficVisibility() != LifetimeTrafficVisibility.SHOW || career == null) {
                    yield hidden(def);
                }
                LifetimeTraffic traffic = career.traffic();
                String raw = traffic == null ? "0" : switch (def.key()) {
                    case "career.sentTrafficSelfReport" -> defaultZero(traffic.sentTrafficSelfReport());
                    case "career.receivedTrafficSelfReport" -> defaultZero(traffic.receivedTrafficSelfReport());
                    case "career.sentTrafficOtherAck" -> defaultZero(traffic.sentTrafficOtherAck());
                    default -> defaultZero(traffic.receivedTrafficOtherAck());
                };
                yield new ResolvedSlotValue(def.key(), def.type().name(), raw, formatBytesString(raw), false);
            }
            case "visitor.ip" -> text(def, visitor == null ? "--" : visitor.ip());
            case "visitor.geo" -> text(def, visitor == null ? "--" : visitor.geo());
            case "visitor.country" -> text(def, visitor == null ? "--" : visitor.country());
            case "visitor.city" -> text(def, visitor == null ? "--" : visitor.city());
            case "visitor.isp" -> text(def, visitor == null ? "--" : visitor.isp());
            case "visitor.asn" -> text(def, visitor == null ? "--" : visitor.asn());
            case "visitor.os" -> text(def, visitor == null ? "--" : visitor.os());
            case "visitor.browser" -> text(def, visitor == null ? "--" : visitor.browser());
            case "visitor.userAgent" -> text(def, visitor == null ? "--" : visitor.userAgent());
            case "visitor.proxyProvider" -> text(def, visitor == null ? "--" : visitor.proxyProvider());
            case "signature.views" -> number(def, stats.cardViews());
            case "signature.clicks" -> number(def, stats.cardClicks());
            case "signature.totalViews" -> number(def, stats.userTotalViews());
            case "signature.totalClicks" -> number(def, stats.userTotalClicks());
            default -> hidden(def);
        };
    }

    private ResolvedSlotValue text(SignatureVariableDefinition def, String val) {
        String safe = (val == null || val.isBlank()) ? "--" : val;
        return new ResolvedSlotValue(def.key(), def.type().name(), safe, safe, false);
    }

    private ResolvedSlotValue number(SignatureVariableDefinition def, long val) {
        String raw = Long.toString(val);
        return new ResolvedSlotValue(def.key(), def.type().name(), raw, formatNumberString(raw), false);
    }

    private ResolvedSlotValue hidden(SignatureVariableDefinition def) {
        return new ResolvedSlotValue(def.key(), def.type().name(), "", "--", true);
    }

    private String resolveAvatarDataUri(User target, UserPrivacySettings privacy) {
        if (!target.isAvatarPubliclyVisible() || privacy.hidesAvatar()) {
            return FALLBACK_AVATAR_DATA_URI;
        }
        String url = resolveAvatarUrl(target);
        if (url == null) {
            return FALLBACK_AVATAR_DATA_URI;
        }
        try {
            if (privacy.allowsBlurredAvatar()) {
                byte[] cached = blurredAvatarDiskCache.get(target.getId(), url);
                if (cached != null && cached.length > 0 && cached.length <= MAX_AVATAR_BYTES) {
                    return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(cached);
                }
                byte[] raw = fetchBounded(url);
                if (raw == null) return FALLBACK_AVATAR_DATA_URI;
                try (InputStream in = new ByteArrayInputStream(raw)) {
                    BufferedImage img = ImageIO.read(in);
                    if (img == null) return FALLBACK_AVATAR_DATA_URI;
                    BufferedImage blurred = ImageBlurUtil.blur(img, 20);
                    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        ImageIO.write(blurred, "jpeg", out);
                        byte[] bytes = out.toByteArray();
                        blurredAvatarDiskCache.put(target.getId(), url, bytes);
                        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes);
                    }
                }
            }
            if (privacy.allowsOriginalAvatar()) {
                byte[] raw = fetchBounded(url);
                if (raw == null) return FALLBACK_AVATAR_DATA_URI;
                String mime = detectImageMime(raw);
                return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(raw);
            }
        } catch (Exception ex) {
            log.debug("Failed to inline avatar for signature uid={}: {}", target.getId(), ex.getMessage());
        }
        return FALLBACK_AVATAR_DATA_URI;
    }

    private @Nullable String resolveAvatarUrl(User user) {
        String raw = user.getAvatar();
        if (raw != null && !raw.isBlank()) {
            try {
                URI uri = URI.create(raw.trim());
                if ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) {
                    return uri.toString();
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        UserRel githubRel = userRelMapper.selectOne(new QueryWrapper<UserRel>()
                .eq("bind_user_id", user.getId())
                .eq("platform", "github")
                .last("LIMIT 1"));
        if (githubRel != null && githubRel.getPlatformUserId() != null && !githubRel.getPlatformUserId().isBlank()) {
            return GITHUB_AVATAR_PREFIX + githubRel.getPlatformUserId().trim() + GITHUB_AVATAR_SUFFIX;
        }
        return null;
    }

    private byte @Nullable [] fetchBounded(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = AVATAR_HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body() == null) {
                return null;
            }
            if (response.body().length == 0 || response.body().length > MAX_AVATAR_BYTES) {
                return null;
            }
            return response.body();
        } catch (Exception ex) {
            return null;
        }
    }

    private static String detectImageMime(byte[] bytes) {
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8 && bytes[2] == (byte) 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 4 && bytes[0] == 0x47 && bytes[1] == 0x49 && bytes[2] == 0x46) {
            return "image/gif";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[8] == 'W' && bytes[9] == 'E') {
            return "image/webp";
        }
        return "application/octet-stream";
    }

    public VisitorContext extractVisitor(HttpServletRequest request) {
        VisitorView view = footerVisitorService.visitor(request);
        String ip = view.ip() == null ? "--" : view.ip();
        String geo = view.geo() == null ? "--" : view.geo();
        String os = view.system() == null ? "--" : view.system();
        String browser = view.browser() == null ? "--" : view.browser();
        String ua = request.getHeader("User-Agent");
        if (ua == null || ua.isBlank()) {
            ua = "--";
        } else if (ua.length() > 160) {
            ua = ua.substring(0, 157) + "...";
        }
        String proxy = view.proxyProvider() == null ? "DIRECT" : view.proxyProvider().name();
        String country = "--";
        String city = "--";
        String isp = "--";
        String asn = "--";
        try {
            if (view.ip() != null) {
                var resp = ipdbManager.queryIPDB(InetAddress.ofLiteral(view.ip()));
                IPGeoData data = resp.geoData() == null ? null : resp.geoData().get();
                if (data != null) {
                    if (data.getCountry() != null) {
                        country = firstNonBlank(data.getCountry().getIso(), data.getCountry().getName(), "--");
                    }
                    if (data.getCity() != null) {
                        city = firstNonBlank(data.getCity().getCnCity(), data.getCity().getName(), "--");
                    }
                    if (data.getNetwork() != null) {
                        isp = firstNonBlank(data.getNetwork().getIsp(), "--");
                    }
                    if (data.getAs() != null && data.getAs().getNumber() != null) {
                        asn = "AS" + data.getAs().getNumber();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return new VisitorContext(ip, geo, country, city, isp, asn, os, browser, ua, proxy);
    }

    private VisitorContext sampleVisitor() {
        return new VisitorContext("203.0.113.42", "CN, Shanghai", "CN", "Shanghai",
                "Example Telecom", "AS64496", "Windows", "Chrome 135", "Mozilla/5.0 Chrome/135.0", "DIRECT");
    }

    private VisitorContext emptyVisitor() {
        return new VisitorContext("--", "--", "--", "--", "--", "--", "--", "--", "--", "DIRECT");
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c;
        }
        return "--";
    }

    private static String defaultZero(@Nullable String raw) {
        return raw == null || raw.isBlank() ? "0" : raw;
    }

    public static String formatDisplay(SignatureVariableType type, String raw) {
        return switch (type) {
            case BYTES -> formatBytesString(raw);
            case DURATION -> formatDurationSeconds(raw);
            case NUMBER -> formatNumberString(raw);
            default -> raw;
        };
    }

    public static String formatNumberString(String raw) {
        if (raw == null || raw.isBlank()) return "0";
        try {
            long val = Long.parseLong(raw.trim());
            return String.format(java.util.Locale.ROOT, "%,d", val);
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    public static String formatBytesString(String raw) {
        if (raw == null || raw.isBlank()) return "0 B";
        try {
            return UnitConverter.autoUnit(Long.parseLong(raw.trim()));
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    public static String formatDurationSeconds(String raw) {
        if (raw == null || raw.isBlank()) return "0m";
        try {
            long seconds = Math.max(0L, (long) Double.parseDouble(raw.trim()));
            long days = seconds / 86_400;
            long hours = (seconds % 86_400) / 3_600;
            long minutes = (seconds % 3_600) / 60;
            if (days > 0) return days + "d " + hours + "h";
            if (hours > 0) return hours + "h " + minutes + "m";
            return minutes + "m";
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    public static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    public record ResolvedSlotValue(
            String variableKey,
            String type,
            String rawValue,
            String displayValue,
            boolean hiddenByPrivacy
    ) {
    }

    public record CardStatsSnapshot(
            long cardViews,
            long cardClicks,
            long userTotalViews,
            long userTotalClicks
    ) {
        public static final CardStatsSnapshot ZERO = new CardStatsSnapshot(0, 0, 0, 0);
    }

    public record VisitorContext(
            String ip,
            String geo,
            String country,
            String city,
            String isp,
            String asn,
            String os,
            String browser,
            String userAgent,
            String proxyProvider
    ) {
    }
}
