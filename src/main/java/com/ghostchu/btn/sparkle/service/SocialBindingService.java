package com.ghostchu.btn.sparkle.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.SocialLoginMapper;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class SocialBindingService {
    private final SocialLoginMapper socialLoginMapper;
    private final ClientRegistrationRepository clients;
    private final UserMapper users;
    private final UserAccountDeletionService deletion;
    @org.springframework.beans.factory.annotation.Autowired
    private SocialCatalog catalog;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.context.ApplicationEventPublisher events;

    public record BindingChange(long uid, boolean linked) {}

    private boolean configured(String key) {
        if (clients.findByRegistrationId(key) != null) return true;
        if (catalog == null) return false;
        try {
            var version = catalog.version(key, 0);
            if (!version.verified()) return false;
            catalog.origin();
            catalog.secret(version);
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }

    public record State(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Button label") String name,
            @Schema(description = "Available for sign-in") boolean enabled,
            @Schema(description = "Built-in provider icon") String brand) {}

    public List<State> states() {
        return socialLoginMapper.listProviderStates().stream()
                .map(row -> new State(row.instanceKey(), row.displayName(), row.usable(),
                        Objects.requireNonNullElse(SocialLoginService.brand(clients, row.instanceKey()),
                                row.providerType().toLowerCase(java.util.Locale.ROOT))))
                .toList();
    }

    public void requireEnabled(String key) {
        if (!socialLoginMapper.existsUsableProvider(key)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    @Transactional
    public void toggle(long uid, String key, boolean enabled) {
        socialLoginMapper.lockPolicyForUpdate();
        if (!AdminPolicy.isAdmin(active(uid))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!enabled) {
            var choices = socialLoginMapper.listAlternativeUsableBoundProviders(key, uid);
            String replacement = choices.stream().filter(this::configured)
                    .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
            socialLoginMapper.setProtectedProvider(replacement);
        } else if (!configured(key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (socialLoginMapper.updateProviderEnabled(key, enabled) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        log.info("Administrator {} set login instance {} enabled={}", uid, key, enabled);
    }

    public record Option(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Button label") String name,
            @Schema(description = "Whether this account is linked") boolean bound,
            @Schema(description = "Available for sign-in") boolean enabled,
            @Schema(description = "Built-in provider icon") String brand) {}

    public List<Option> options(long uid, boolean unpublished) {
        var result = new ArrayList<Option>();
        if (!(clients instanceof Iterable<?> registrations)) return result;
        var user = users.selectById(uid);
        if (user == null || user.isSuspended()) return result;
        for (Object value : registrations) {
            if (!(value instanceof ClientRegistration client)) continue;
            String key = client.getRegistrationId();
            if (!key.matches("[a-z][a-z0-9_-]{0,63}")) continue;
            var active = socialLoginMapper.listUsableBindingDisplayNames(key);
            if (unpublished != active.isEmpty()) continue;
            if (unpublished && (!AdminPolicy.isAdmin(user) || key.equals("github")
                    || socialLoginMapper.existsProviderByKey(key))) continue;
            boolean bound = socialLoginMapper.existsUserBinding(uid, key);
            result.add(new Option(key, active.isEmpty() ? client.getClientName() : active.getFirst(),
                    bound, !active.isEmpty(), SocialLoginService.brand(clients, key)));
        }
        if (!unpublished) {
            for (var row : socialLoginMapper.listManagedBindingOptions(uid)) {
                result.add(new Option(row.instanceKey(), row.displayName(), row.bound(), true,
                        row.providerType().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        return result;
    }

    @Transactional
    public User authenticate(String key, OAuth2User principal, Long bindUser, boolean verify) {
        if (verify && bindUser == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var identity = identify(key, principal);
        var client = clients.findByRegistrationId(key);
        var details = client.getProviderDetails();
        boolean oidc = client.getScopes().contains("openid");
        String field = details.getUserInfoEndpoint().getUserNameAttributeName();
        if (bindUser != null) {
            socialLoginMapper.lockPolicyForUpdate();
            User owner = active(bindUser);
            if (verify) {
                if (!AdminPolicy.isAdmin(owner)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                socialLoginMapper.insertDeploymentProvider(key, oidc ? "OIDC" : "OAUTH2",
                        client.getClientName(), "/login/oauth2/code/" + key);
                socialLoginMapper.insertDeploymentProviderConfig(key, client.getClientId(),
                        details.getAuthorizationUri(), field);
                socialLoginMapper.activateDeploymentProvider(key);
                log.info("Administrator {} verified login instance {}", bindUser, key);
                return owner;
            }
        }
        boolean allowed = "github".equals(key) || socialLoginMapper.existsUsableDeploymentConfig(
                key, bindUser == null, client.getClientId(), details.getAuthorizationUri(), field);
        requireEnabled(key);
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return resolve(identity,bindUser);
    }

    @Transactional
    public User managed(SocialIdentity identity, int version, Long bindUser) {
        if (bindUser != null) {
            socialLoginMapper.lockPolicyForUpdate();
            active(bindUser);
        }
        if (!Boolean.TRUE.equals(socialLoginMapper.isManagedProviderAllowed(
                identity.instance(), version, bindUser == null))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return resolve(identity, bindUser);
    }

    private User resolve(SocialIdentity identity, Long bindUser) {
        String key = identity.instance();
        if (bindUser != null) {
            int count = socialLoginMapper.insertUserBindingIfAbsent(key, identity.subject(), identity.issuer(), bindUser);
            if (count != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
            if (events != null) events.publishEvent(new BindingChange(bindUser,true));
            log.info("Bound login instance {} for user {}", key, bindUser);
        }
        Long uid = socialLoginMapper.selectBoundUserId(key, identity.subject(), identity.issuer());
        User user = active(Objects.requireNonNull(uid));
        socialLoginMapper.touchUserLastLogin(uid);
        return user;
    }

    public boolean needsRegistration(SocialIdentity identity) {
        return socialLoginMapper.needsRegistration(identity.instance(), identity.subject());
    }

    public SocialIdentity identify(String key, OAuth2User principal) {
        var client = Objects.requireNonNull(clients.findByRegistrationId(key));
        var details = client.getProviderDetails();
        boolean oidc = client.getScopes().contains("openid");
        var id = SocialIdentity.authenticated(oidc ? Provider.OIDC : Provider.OAUTH2, key, principal,
                details.getUserInfoEndpoint().getUserNameAttributeName());
        if (oidc && !Objects.equals(id.issuer(), details.getIssuerUri())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return id;
    }

    @Transactional
    public void unlink(long uid, String key, String recent) {
        socialLoginMapper.lockPolicyForUpdate();
        User owner = active(uid);
        if (key.equals(recent) || !configured(recent)
                || !socialLoginMapper.existsUsableBoundProvider(uid, recent)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (socialLoginMapper.deleteUserBinding(uid, key) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        deletion.revokeSessionsStrict(owner.getId().toString());
        if (events != null) events.publishEvent(new BindingChange(uid,false));
        log.info("Unlinked login instance {} for user {}", key, uid);
    }

    private User active(long uid) {
        var user = users.selectForUpdate(uid);
        var state = deletion.status(uid).state();
        if (user == null || user.isSuspended() || "PENDING".equals(state) || "COMPLETED".equals(state)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return user;
    }
}
