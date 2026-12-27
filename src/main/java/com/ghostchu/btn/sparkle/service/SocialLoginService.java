package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mapper.SocialLoginMapper;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import java.net.URI;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SocialLoginService {
    private final SocialLoginMapper socialLoginMapper;
    private final ClientRegistrationRepository clients;

    static String brand(ClientRegistrationRepository clients, String key) {
        var client = clients.findByRegistrationId(key);
        if (client == null) return null;
        return brandForEndpoint(client.getProviderDetails().getAuthorizationUri());
    }

    static String brandForEndpoint(String endpoint) {
        if (endpoint == null) return null;
        String host = URI.create(endpoint).getHost();
        if (host == null) return null;
        return switch (host.toLowerCase(java.util.Locale.ROOT)) {
            case "github.com" -> "github";
            case "accounts.google.com" -> "google";
            case "login.microsoftonline.com", "login.live.com", "login.partner.microsoftonline.cn" -> "microsoft";
            case "oauth.telegram.org", "oauth.telegram.org." -> "telegram";
            case "www.facebook.com", "facebook.com" -> "facebook";
            case "discord.com", "discordapp.com" -> "discord";
            case "x.com", "twitter.com" -> "x";
            case "connect.qq.com", "graph.qq.com" -> "qq";
            case "open.weixin.qq.com" -> "wechat";
            case "steamcommunity.com" -> "steam";
            case "afdian.com", "afdian.net", "ifdian.net" -> "afdian";
            default -> null;
        };
    }

    public record Button(
            @Schema(description = "Unique sign-in instance key") String key,
            @Schema(description = "Button label") String name,
            @Schema(description = "Custom HTTPS icon URL") String iconUrl,
            @Schema(description = "Button fill in hexadecimal RGB") String backgroundColor,
            @Schema(description = "Button foreground in hexadecimal RGB") String textColor,
            @Schema(description = "Built-in provider icon") String brand) {
        public boolean valid() {
            if (key == null || name == null || name.isBlank() || name.length() > 100
                    || !color(backgroundColor) || !color(textColor)) return false;
            if (iconUrl == null) return true;
            try {
                URI uri = URI.create(iconUrl);
                return iconUrl.length() <= 2048 && "https".equals(uri.getScheme())
                        && uri.getHost() != null && uri.getUserInfo() == null;
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }

        private static boolean color(String value) {
            return value == null || value.matches("#[0-9A-Fa-f]{6}");
        }
    }

    public List<Button> buttons() {
        return socialLoginMapper.listUsableButtons().stream()
                .map(row -> new Button(row.instanceKey(), row.displayName(), row.iconUrl(),
                        row.backgroundColor(), row.textColor(),
                        java.util.Objects.requireNonNullElse(brand(clients, row.instanceKey()),
                                row.providerType().toLowerCase(java.util.Locale.ROOT))))
                .toList();
    }

    @Transactional
    public void save(List<Button> buttons) {
        socialLoginMapper.lockPolicyForUpdate();
        var keys = new HashSet<String>();
        for (var button : buttons) {
            if (button == null || !button.valid() || !keys.add(button.key())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        if (keys.isEmpty() || !keys.equals(new HashSet<>(buttons().stream().map(Button::key).toList()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        int order = 0;
        for (var button : buttons) {
            socialLoginMapper.updateProviderButton(order++, button.name().strip(), button.iconUrl(),
                    button.backgroundColor(), button.textColor(), button.key());
        }
    }
}
