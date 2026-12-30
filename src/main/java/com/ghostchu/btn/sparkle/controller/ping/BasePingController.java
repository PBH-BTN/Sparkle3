package com.ghostchu.btn.sparkle.controller.ping;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.security.ClientAuthenticationCredential;
import com.ghostchu.btn.sparkle.service.IPowCaptchaService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import com.ghostchu.btn.sparkle.util.HexUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.InetAddress;

@Component
public class BasePingController {
    @Autowired
    protected HttpServletRequest request;
    @Autowired
    private IUserappService userappService;
    @Autowired
    private IPowCaptchaService pingCaptchaService;
    @Autowired
    private PointsService pointsService;

    public boolean validatePowCaptcha() {
        String powId = request.getHeader("X-BTN-PowID");
        String powSolution = request.getHeader("X-BTN-PowSolution");
        if (powId == null || powSolution == null) {
            return false;
        }
        return pingCaptchaService.validateSession(powId, powSolution);
    }

    public boolean isAcceptablePublicIp(@NotNull String ip) {
        try {
            InetAddress inetAddress = InetAddress.ofLiteral(ip);
            // we only accept internet public IPs
            return !inetAddress.isAnyLocalAddress() && !inetAddress.isLoopbackAddress() && !inetAddress.isLinkLocalAddress() && !inetAddress.isSiteLocalAddress() && !inetAddress.isMulticastAddress();
        } catch (Exception e) {
            return false;
        }
    }

    protected String trimNATail(String s) {
        if (s == null) return null;
        if (s.endsWith("(n/a)")) {
            return s.substring(0, s.length() - 5);
        }
        return s.trim();
    }

    @NotNull
    protected Userapp verifyUserApplicationForSubmission(boolean recordPoints)
            throws UserApplicationNotFoundException, UserApplicationBannedException, AccessDeniedException {
        Userapp app = requireUserApplication();
        if (app.isSuspended()) {
            throw new UserApplicationBannedException(app.getBannedReason());
        }
        if (recordPoints) {
            pointsService.recordAppActivity(app.getOwner(), app.getId());
        }
        return app;
    }

    @NotNull
    protected Userapp verifyUserApplicationForSubmission(
            boolean recordPoints,
            @NotNull HttpServletRequest httpRequest,
            @NotNull InetAddress remoteIp
    ) throws UserApplicationNotFoundException, UserApplicationBannedException, AccessDeniedException {
        Userapp app = requireUserApplication(httpRequest, remoteIp);
        if (app.isSuspended()) {
            throw new UserApplicationBannedException(app.getBannedReason());
        }
        if (recordPoints) {
            pointsService.recordAppActivity(app.getOwner(), app.getId());
        }
        return app;
    }

    @NotNull
    protected Userapp verifyUserApplicationForRead(boolean recordPoints)
            throws UserApplicationNotFoundException, AccessDeniedException {
        Userapp app = requireUserApplication();
        if (recordPoints && !app.isSuspended()) {
            pointsService.recordAppActivity(app.getOwner(), app.getId());
        }
        return app;
    }

    @NotNull
    private Userapp requireUserApplication() throws UserApplicationNotFoundException, AccessDeniedException {
        Userapp app = authenticateUserApplication();
        if (app == null) {
            throw new UserApplicationNotFoundException();
        }
        return app;
    }

    @NotNull
    private Userapp requireUserApplication(
            @NotNull HttpServletRequest httpRequest,
            @NotNull InetAddress remoteIp
    ) throws UserApplicationNotFoundException, AccessDeniedException {
        Userapp app = authenticateUserApplication(httpRequest, remoteIp);
        if (app == null) {
            throw new UserApplicationNotFoundException();
        }
        return app;
    }

    @Nullable
    protected Userapp verifyUserApplicationFailSafe() throws AccessDeniedException {
        Userapp app = authenticateUserApplication();
        if (app != null && !app.isSuspended()) {
            pointsService.recordAppActivity(app.getOwner(), app.getId());
        }
        return app;
    }

    @Nullable
    private Userapp authenticateUserApplication() throws AccessDeniedException {
        return authenticateUserApplication(request, null);
    }

    @Nullable
    private Userapp authenticateUserApplication(
            @NotNull HttpServletRequest httpRequest,
            @Nullable InetAddress remoteIp
    ) throws AccessDeniedException {
        var cred = cred(httpRequest);
        cred.verifyOrThrow();
        InetAddress resolvedIp = remoteIp != null ? remoteIp : InetAddress.ofLiteral(httpRequest.getRemoteAddr());
        return userappService.loginViaCredential(cred.appId(), cred.appSecret(), cred.installationId(),
                resolvedIp, httpRequest.getHeader("User-Agent"));
    }

    @Nullable
    protected Userapp authenticateForRules() {
        try {
            return verifyUserApplicationFailSafe();
        } catch (AccessDeniedException exception) {
            return null;
        }
    }

    @Nullable
    protected Userapp authenticateForRulesPoints() {
        Userapp userapp = authenticateForRules();
        return userapp == null || userapp.isSuspended() ? null : userapp;
    }

    public String cutPeerId(String in) {
        return HexUtil.cutPeerId(in);
    }

    public String sanitizeU0(String in) {
        return HexUtil.sanitizeU0(in);
    }

    @NotNull
    public ClientAuthenticationCredential cred(@NotNull HttpServletRequest request) {
        ClientAuthenticationCredential cred = readModernFromHeader(request);
        if (cred.isValid()) {
            return cred;
        }
        cred = readModernFromAuthentication(request);
        if (cred.isValid()) {
            return cred;
        }
        cred = readOldModernFromAuthentication(request); // 显然，BUG 变成了特性
        if (cred.isValid()) {
            return cred;
        }
        cred = readQueryFromUri(request); // 显然，BUG 变成了特性
        if (cred.isValid()) {
            return cred;
        }
        cred = readLegacy(request);
        return cred;
    }

    @NotNull
    private ClientAuthenticationCredential readQueryFromUri(@NotNull HttpServletRequest request) {
        String appId = request.getParameter("appId");
        String appSecret = request.getParameter("appSecret");
        String installationId = request.getParameter("installationId");
        return new ClientAuthenticationCredential(appId, appSecret, installationId);
    }

    @NotNull
    private ClientAuthenticationCredential readOldModernFromAuthentication(@NotNull HttpServletRequest request) {
        String header = request.getHeader("Authentication");
        if (header == null) {
            return new ClientAuthenticationCredential(null, null, null);
        }
        header = header.substring(7);
        String[] parser = header.split("@", 2);
        if (parser.length == 2) {
            return new ClientAuthenticationCredential(parser[0], parser[1], null);
        }
        return new ClientAuthenticationCredential(null, null, null);
    }

    @NotNull
    private ClientAuthenticationCredential readModernFromAuthentication(@NotNull HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null) {
            return new ClientAuthenticationCredential(null, null, null);
        }
        header = header.substring(7);
        String[] parser = header.split("@", 2);
        if (parser.length == 2) {
            return new ClientAuthenticationCredential(parser[0], parser[1], null);
        }
        return new ClientAuthenticationCredential(null, null, null);
    }

    @NotNull
    private ClientAuthenticationCredential readModernFromHeader(@NotNull HttpServletRequest request) {
        String appId = request.getHeader("X-BTN-AppID");
        String appSecret = request.getHeader("X-BTN-AppSecret");
        String installationId = request.getHeader("X-BTN-InstallationID");
        return new ClientAuthenticationCredential(appId, appSecret, installationId);
    }

    @NotNull
    private ClientAuthenticationCredential readLegacy(@NotNull HttpServletRequest request) {
        String appId = request.getHeader("BTN-AppID");
        String appSecret = request.getHeader("BTN-AppSecret");
        return new ClientAuthenticationCredential(appId, appSecret, null);
    }
}
