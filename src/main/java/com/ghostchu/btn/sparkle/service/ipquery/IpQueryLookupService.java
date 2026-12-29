package com.ghostchu.btn.sparkle.service.ipquery;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.AbuseIpDbView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentAccess;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentScopeOption;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.GeoView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.LookupResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.IpQueryCommentMapper;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbQueryService;
import com.ghostchu.btn.sparkle.service.ai.AiModerationService;
import com.ghostchu.btn.sparkle.service.impl.QueryIpServiceImpl;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

@Service
@RequiredArgsConstructor
public class IpQueryLookupService {
    private final QueryIpServiceImpl queryIpService;
    private final IPDBManager geoIpManager;
    private final IpQuerySettingsService settingsService;
    private final AiModerationService moderationService;
    private final IpQueryCommentMapper commentMapper;
    @Autowired(required = false)
    private AbuseIpDbQueryService abuseIpDbQueryService;

    public LookupResponse lookup(String value, Userapp app) throws BusinessException {
        return lookup(value, app, false);
    }

    public LookupResponse lookup(String value, Userapp app, boolean includeAbuseIpDb) throws BusinessException {
        IpScope scope = IpScope.parse(value);
        int commentPrefix = scope.defaultCommentPrefix();
        IpScope commentScope = scope.withCommentPrefix(commentPrefix);
        GeoView geoStart = geo(scope.network().getLower().toInetAddress());
        GeoView geoEnd = geo(scope.network().getUpper().toInetAddress());
        CommentAccess access = access();
        List<CommentScopeOption> commentScopes = new ArrayList<>();
        for (Integer prefix : IpScope.supportedPrefixes(scope.version())) {
            commentScopes.add(new CommentScopeOption(
                    prefix,
                    scope.withCommentPrefix(prefix).canonicalCidr(),
                    prefix == commentPrefix
            ));
        }
        long commentsCount = access.visible() ? commentMapper.countApprovedInScope(commentScope.postgresValue()) : 0L;

        QueryIpServiceImpl.IpQueryResult activity;
        AbuseIpDbView abuseIpDb = null;
        if (includeAbuseIpDb && abuseIpDbQueryService != null) {
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                CompletableFuture<AbuseIpDbView> abuseFuture = CompletableFuture.supplyAsync(() -> {
                    try {
                        return abuseIpDbQueryService.lookup(scope);
                    } catch (Exception ignored) {
                        return null;
                    }
                }, executor);
                activity = queryIpService.queryForDisplay(scope.canonicalCidr(), app);
                abuseIpDb = abuseFuture.join();
            }
        } else {
            activity = queryIpService.queryForDisplay(scope.canonicalCidr(), app);
        }

        return new LookupResponse(
                scope.input(),
                scope.normalizedAddress(),
                scope.canonicalCidr(),
                scope.scopeStart(),
                scope.scopeStart(),
                scope.scopeEnd(),
                scope.version(),
                scope.prefixLength(),
                scope.totalAddresses(),
                scope.expandedAddress(),
                scope.binaryAddress(),
                scope.decimalAddress(),
                scope.reverseDnsName(),
                scope.flags(),
                scope.globallyRoutable(),
                commentScope.canonicalCidr(),
                commentPrefix,
                commentsCount,
                List.copyOf(commentScopes),
                geoStart,
                geoEnd,
                activity,
                access,
                OffsetDateTime.now(),
                abuseIpDb
        );
    }

    public CommentAccess access() {
        var settings = settingsService.get();
        return new CommentAccess(
                settings.commentsVisible(),
                settings.commentsVisible() && settings.commentsEnabled(),
                moderationService.enabled(),
                settings.maxLength(),
                settings.hourlyLimit()
        );
    }

    private GeoView geo(InetAddress address) {
        try {
            IPGeoData data = geoIpManager.queryIPDB(address).geoData().get();
            if (data == null) {
                return null;
            }
            IPGeoData.ASData as = data.getAs();
            IPGeoData.ASData.ASNetwork network = as == null ? null : as.getNetwork();
            return new GeoView(
                    data.getCountry() == null ? null : data.getCountry().getName(),
                    data.getCountry() == null ? null : data.getCountry().getIso(),
                    data.getCity() == null ? null : data.getCity().getCnProvince(),
                    data.getCity() == null
                            ? null
                            : firstNonBlank(
                                    data.getCity().getCnCity(),
                                    data.getCity().getName()
                            ),
                    data.getCity() == null ? null : data.getCity().getCnDistricts(),
                    as == null || as.getNumber() == null
                            ? null
                            : "AS" + as.getNumber(),
                    as == null ? null : as.getOrganization(),
                    network == null ? null : network.getIpAddress()
                            + (network.getPrefixLength() == null
                            ? ""
                            : "/" + network.getPrefixLength()),
                    data.getNetwork() == null ? null : data.getNetwork().getIsp(),
                    data.getNetwork() == null
                            ? null
                            : data.getNetwork().getNetType()
            );
        } catch (Exception exception) {
            return null;
        }
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second;
    }
}
