package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class SocialLoginTasks {
    private final UserMessageService messages;
    private final SocialBindingService bindings;
    private final SocialCatalog catalog;
    private final ClientRegistrationRepository clients;
    private final Map<String,Boolean> status = new ConcurrentHashMap<>();

    public Map<String,Boolean> health() { return Map.copyOf(status); }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @MonitoredScheduledTask(id = "social-binding-notice", group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.social-binding-notice.name",
            descriptionKey = "admin.tasks.items.social-binding-notice.description", scheduleType = TaskScheduleType.EVENT)
    public void notifyOwner(SocialBindingService.BindingChange event) throws Exception {
        messages.publishSystemToUser(event.uid(), NotificationCategory.ACCOUNT_SECURITY,
                "登录方式已变更 / Sign-in methods changed",
                (event.linked() ? "你的账户已绑定新的登录方式。A sign-in method was linked."
                        : "你的账户已移除一种登录方式。A sign-in method was removed.")
                        + "\n如果并非本人操作，请联系管理员。Contact an administrator if this was unexpected.", true);
    }

    @Scheduled(fixedDelay = 600000, initialDelay = 60000)
    @MonitoredScheduledTask(id = "social-provider-health", group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.social-provider-health.name",
            descriptionKey = "admin.tasks.items.social-provider-health.description",
            scheduleType = TaskScheduleType.FIXED_DELAY, intervalMillis = 600000, initialDelayMillis = 60000)
    public void check() {
        var active = bindings.states().stream().filter(SocialBindingService.State::enabled).toList();
        status.keySet().retainAll(active.stream().map(SocialBindingService.State::key).toList());
        if (active.isEmpty()) MonitoredTaskOutcome.skipped("No active providers");
        for (var entry : active) {
            boolean available;
            try { available = probe(entry.key()); }
            catch (Exception failure) { available = false; }
            status.put(entry.key(), available);
            if (!available) {
                log.warn("Sign-in endpoint unavailable for {}", entry.key());
                MonitoredTaskOutcome.failure("A sign-in endpoint is unreachable");
            }
        }
    }

    private boolean probe(String key) throws Exception {
        var client = clients.findByRegistrationId(key);
        URI uri;
        if (client != null) {
            uri = URI.create(client.getProviderDetails().getAuthorizationUri());
        } else {
            var item = catalog.version(key, 0);
            catalog.secret(item);
            boolean ldap = item.type() == Provider.LDAP;
            uri = SocialCatalog.endpoint(item.settings().get("authorization"), ldap);
            if (ldap) {
                try (var socket = new Socket()) {
                    int port = uri.getPort() > 0 ? uri.getPort() : "ldaps".equals(uri.getScheme()) ? 636 : 389;
                    socket.connect(new InetSocketAddress(uri.getHost(),port),3000);
                    return socket.isConnected();
                }
            }
        }
        if (!"https".equals(uri.getScheme())) return false;
        HttpURLConnection request = (HttpURLConnection) uri.toURL().openConnection();
        try {
            request.setInstanceFollowRedirects(false);
            request.setConnectTimeout(3000);
            request.setReadTimeout(3000);
            request.setRequestMethod("HEAD");
            int code = request.getResponseCode();
            return code >= 200 && code < 500 && code != 404 && code != 410;
        } finally { request.disconnect(); }
    }
}
