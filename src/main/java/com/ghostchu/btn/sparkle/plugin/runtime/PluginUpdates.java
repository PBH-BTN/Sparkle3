package com.ghostchu.btn.sparkle.plugin.runtime;

import com.ghostchu.btn.sparkle.plugin.api.UserPagePlugin;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/** Same-origin, signed-in, server-to-client public plugin updates only. Never send identity data. */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
public class PluginUpdates extends BinaryWebSocketHandler implements WebSocketConfigurer {
    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final PluginManager plugins;

    public PluginUpdates(PluginManager plugins) {
        this.plugins = plugins;
    }

    private record Client(String pluginId, WebSocketSession socket) {}

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this, "/api/ui/plugins/*/updates");
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String[] path = session.getUri().getPath().split("/");
        String id = path[path.length - 2];
        if (!(session.getPrincipal() instanceof org.springframework.security.core.Authentication auth)
                || !(auth.getPrincipal() instanceof SparkleUserDetails)
                || plugins.getPlugin(id).filter(p -> p.getState() == PluginState.ENABLED
                && p.getInstance() instanceof UserPagePlugin).isEmpty()) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        clients.put(session.getId(), new Client(id, new ConcurrentWebSocketSessionDecorator(session, 3000, 65536)));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        clients.remove(session.getId());
    }

    public void broadcast(String pluginId, byte[] bytes) {
        clients.forEach((id, client) -> {
            if (!client.pluginId().equals(pluginId)) return;
            try {
                if (bytes == null) client.socket().close();
                else client.socket().sendMessage(new BinaryMessage(bytes));
            } catch (Exception failure) {
                clients.remove(id);
                try { client.socket().close(); } catch (Exception ignored) {}
            }
        });
    }
}
