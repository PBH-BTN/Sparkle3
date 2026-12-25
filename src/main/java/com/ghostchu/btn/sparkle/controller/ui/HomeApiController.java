package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.HomeStats;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.SessionResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.TrafficSummary;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.UserView;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.HomepageStatisticsRefreshService;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.NavigationService;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@Tag(name = "Homepage and session")
@RequestMapping("/api/ui")
public class HomeApiController {
    private final RedisTemplate<String, Long> redisTemplate;
    private final IUserSwarmStatisticsService userSwarmStatisticsService;
    private final IUserService userService;
    private final AdminConfigService adminConfigService;
    private final NavigationService navigationService;
    private final PointsService pointsService;
    private final UserPrivacyService privacyService;
    private final HomepageStatisticsRefreshService homepageStatisticsRefreshService;
    private final SessionImpersonationService impersonationService;

    public HomeApiController(@Qualifier("stringLongRedisTemplate") RedisTemplate<String, Long> redisTemplate,
                             IUserSwarmStatisticsService userSwarmStatisticsService,
                             IUserService userService,
                             AdminConfigService adminConfigService,
                             NavigationService navigationService,
                             PointsService pointsService,
                             UserPrivacyService privacyService,
                             HomepageStatisticsRefreshService homepageStatisticsRefreshService,
                             SessionImpersonationService impersonationService) {
        this.redisTemplate = redisTemplate;
        this.userSwarmStatisticsService = userSwarmStatisticsService;
        this.userService = userService;
        this.adminConfigService = adminConfigService;
        this.navigationService = navigationService;
        this.pointsService = pointsService;
        this.privacyService = privacyService;
        this.homepageStatisticsRefreshService = homepageStatisticsRefreshService;
        this.impersonationService = impersonationService;
    }

    @GetMapping("/session")
    @Operation(summary = "Read the current Sparkle account session",
        description = "Returns authenticated account data, traffic summary when enabled, and visible navigation. Anonymous requests return authenticated=false. Browser clients should call this before their first write to obtain the XSRF-TOKEN cookie.")
    @ApiResponse(responseCode = "200", description = "OK",
        headers = @Header(name = "Set-Cookie", description = "May initialize the XSRF-TOKEN cookie for subsequent browser writes.", schema = @Schema(type = "string")),
        useReturnTypeSchema = true)
    public SessionResponse session(@AuthenticationPrincipal SparkleUserDetails userDetails,
                                   CsrfToken csrfToken,
                                   HttpServletRequest request) {
        // Materialize the SPA CSRF token so the XSRF-TOKEN cookie exists before any write request.
        csrfToken.getToken();
        if (userDetails == null) {
            return SessionResponse.anonymous();
        }
        var user = userService.getById(userDetails.getUserId());
        if (user == null) {
            return SessionResponse.anonymous();
        }
        var impersonation = impersonationService.current(request);
        if (impersonation == null) {
            try {
                pointsService.awardDailyLogin(user.getId());
            } catch (Exception ignored) {
                // A points failure must not prevent the session from loading.
            }
        }
        var statisticsConfig = adminConfigService.get();
        var navigation = navigationService.listPublic();
        if (!statisticsConfig.swarmStatisticsEnabled()) {
            return new SessionResponse(
                    true,
                    UserView.from(user, privacyService.get(user.getId())),
                    null,
                    navigation,
                    impersonation
            );
        }
        var statistics = userSwarmStatisticsService.getUserWindowTraffic(user.getId());
        return new SessionResponse(
                true,
                UserView.from(user, privacyService.get(user.getId())),
                TrafficSummary.from(
                        statistics,
                        statisticsConfig.swarmStatisticsWindowDays()
                ),
                navigation,
                impersonation
        );
    }

    @GetMapping("/home")
    @Operation(summary = "Read home activity totals and visibility",
        description = "Returns ban, application, and swarm counts over several rolling periods and indicates which statistics groups the caller may see.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public HomeStats home(@AuthenticationPrincipal SparkleUserDetails principal) {
        var enabledModules = new LinkedHashMap<>(homepageStatisticsRefreshService.enabledModules());
        var trafficAccess = adminConfigService.homepageTrafficAccess(principal == null ? null : userService.getById(principal.getUserId()));
        enabledModules.put("network-traffic", trafficAccess.traffic());
        enabledModules.put("network-reported", trafficAccess.reported());
        enabledModules.put("network-confirmed", trafficAccess.confirmed());
        enabledModules.put("network-activity", trafficAccess.activity());
        enabledModules.put("network-average-loss", trafficAccess.averageLoss());
        enabledModules.put("network-total-loss", trafficAccess.totalLoss());
        return new HomeStats(
                readStats(
                        RedisKeyConstant.STATS_BANHISTORY_ALLTIME,
                        RedisKeyConstant.STATS_BANHISTORY_30DAYS,
                        RedisKeyConstant.STATS_BANHISTORY_14DAYS,
                        RedisKeyConstant.STATS_BANHISTORY_7DAYS,
                        RedisKeyConstant.STATS_BANHISTORY_24HOURS
                ),
                readStats(
                        RedisKeyConstant.STATS_USERAPP_ALLTIME,
                        RedisKeyConstant.STATS_USERAPP_30DAYS,
                        RedisKeyConstant.STATS_USERAPP_14DAYS,
                        RedisKeyConstant.STATS_USERAPP_7DAYS,
                        RedisKeyConstant.STATS_USERAPP_24HOURS
                ),
                readStats(
                        RedisKeyConstant.STATS_SWARMTRACKER_ALLTIME,
                        RedisKeyConstant.STATS_SWARMTRACKER_30DAYS,
                        RedisKeyConstant.STATS_SWARMTRACKER_14DAYS,
                        RedisKeyConstant.STATS_SWARMTRACKER_7DAYS,
                        RedisKeyConstant.STATS_SWARMTRACKER_24HOURS
                ),
                enabledModules
        );
    }

    private Map<String, Long> readStats(RedisKeyConstant allTime,
                                        RedisKeyConstant last30Days,
                                        RedisKeyConstant last14Days,
                                        RedisKeyConstant last7Days,
                                        RedisKeyConstant last24Hours) {
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("allTime", read(allTime));
        stats.put("last30Days", read(last30Days));
        stats.put("last14Days", read(last14Days));
        stats.put("last7Days", read(last7Days));
        stats.put("last24Hours", read(last24Hours));
        return stats;
    }

    private long read(RedisKeyConstant key) {
        Long value = redisTemplate.opsForValue().get(key.getKey());
        return value == null ? 0 : value;
    }
}
