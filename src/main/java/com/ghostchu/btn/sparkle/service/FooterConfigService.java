package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterAudience;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterColumnView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterConfigView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterLinkView;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterMetricSetting;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlock;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarBlockType;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterRightSidebarIconItem;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterSupportButton;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class FooterConfigService {
    public static final String CONFIG_KEY = "sparkle.footer.config";
    private static final Duration CACHE_TTL = Duration.ofSeconds(5);
    private static final int MAX_COLUMNS = 12;
    private static final int MAX_LINKS_PER_COLUMN = 30;
    private static final int MAX_RIGHT_SIDEBAR_BLOCKS = 20;
    private static final int MAX_ICONS_PER_ROW = 16;
    private static final String AFDIAN_ICON_URL = "/img/afdian-support.svg";
    private static final Set<String> ALLOWED_BADGE_PRESETS = Set.of(
            "afdian",
            "buymeacoffee",
            "patreon",
            "kofi-blue",
            "kofi-red",
            "kofi-dark",
            "paypal-pill",
            "paypal-donate",
            "paypal-donate-cc",
            "custom"
    );
    private static final Set<String> ALLOWED_ICON_KEYS = Set.of(
            "github",
            "discord",
            "telegram",
            "x",
            "bilibili",
            "qq",
            "youtube",
            "reddit",
            "mastodon",
            "bluesky",
            "email",
            "rss",
            "globe",
            "docs",
            "heart",
            "chat",
            "custom"
    );
    private static final String DEFAULT_DISCLAIMER_ZH = """
            Sparkle BTN 是由 PBH-BTN 运营和维护的 BitTorrent 威胁情报网络。
            使用 BTN 服务的用户自愿运行 BTN 客户端软件，并为此网络贡献数据。
            此网络将为如 BTN 客户端防火墙软件提供重要防护数据，用于抵御互联网恶意攻击。
            Sparkle BTN 并不是 BT Tracker 或 BT 客户端，因此不辅助进行用户连接。
            也不参与存储、传输、共享任何 BitTorrent 流量、数据、资料或者 Info Hash。""";
    private static final String DEFAULT_DISCLAIMER_EN = """
            Sparkle BTN is a BitTorrent threat intelligence network operated and maintained by PBH-BTN.
            Users of BTN services voluntarily run BTN client software and contribute data to this network.
            The network provides essential protection data to applications such as BTN client firewalls, helping defend against malicious internet activity.
            Sparkle BTN is not a BitTorrent tracker or client and therefore does not facilitate user connections.
            It does not store, transmit, or share any BitTorrent traffic, data, material, or Info Hash.""";

    public enum Metric {
        LOAD_AVERAGE("loadAverage"),
        CPU("cpu"),
        MEMORY("memory"),
        SYSTEM_UPTIME("systemUptime"),
        SERVER_UPTIME("serverUptime"),
        DISK_IO("diskIo"),
        NETWORK("network"),
        HTTP_RPS("httpRps"),
        SQL_QPS("sqlQps"),
        REDIS_QPS("redisQps"),
        HTTP_API_AVERAGE("httpApiAverage"),
        HTTP_API_P99("httpApiP99"),
        HTTP_PING_AVERAGE("httpPingAverage"),
        HTTP_PING_P99("httpPingP99"),
        HTTP_OTHER_AVERAGE("httpOtherAverage"),
        HTTP_OTHER_P99("httpOtherP99");

        private final String key;

        Metric(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    private final DatabaseConfigService databaseConfigService;
    private final ObjectMapper objectMapper;
    private final FooterConfigView defaults;
    private volatile FooterConfigView cached;
    private volatile long cacheExpiresAt;
    private volatile boolean defaultStored;

    public FooterConfigService(DatabaseConfigService databaseConfigService, ObjectMapper objectMapper) {
        this.databaseConfigService = databaseConfigService;
        this.objectMapper = objectMapper;
        List<FooterMetricSetting> metricSettings = new ArrayList<>();
        for (Metric metric : Metric.values()) {
            metricSettings.add(new FooterMetricSetting(metric.key(), true, FooterAudience.ADMIN));
        }
        this.defaults = new FooterConfigView(
                DEFAULT_DISCLAIMER_ZH,
                DEFAULT_DISCLAIMER_EN,
                FooterAudience.AUTHENTICATED,
                "",
                FooterAudience.AUTHENTICATED,
                List.of(),
                FooterAudience.AUTHENTICATED,
                FooterAudience.AUTHENTICATED,
                FooterAudience.AUTHENTICATED,
                FooterAudience.MODERATOR,
                List.copyOf(metricSettings),
                defaultSupportButtons(),
                defaultRightSidebarBlocks()
        );
    }

    public @NotNull FooterConfigView get() {
        long now = System.currentTimeMillis();
        if (cached != null && now < cacheExpiresAt) {
            return cached;
        }
        synchronized (this) {
            if (cached != null && now < cacheExpiresAt) {
                return cached;
            }
            cached = load();
            cacheExpiresAt = now + CACHE_TTL.toMillis();
            return cached;
        }
    }

    @Transactional
    public @NotNull FooterConfigView update(@NotNull FooterConfigView config,
                                            @Nullable Long operatorId) throws BusinessException {
        FooterConfigView normalized = normalize(config);
        ensureDefaultStored();
        databaseConfigService.update(CONFIG_KEY, serialize(normalized), operatorId);
        cached = normalized;
        cacheExpiresAt = System.currentTimeMillis() + CACHE_TTL.toMillis();
        return normalized;
    }

    private FooterConfigView load() {
        try {
            ensureDefaultStored();
            String json = databaseConfigService.getRawValues(List.of(CONFIG_KEY)).get(CONFIG_KEY);
            if (json == null || json.isBlank()) {
                return defaults;
            }
            return normalize(objectMapper.readValue(json, FooterConfigView.class));
        } catch (Exception exception) {
            return cached == null ? defaults : cached;
        }
    }

    private void ensureDefaultStored() throws BusinessException {
        if (defaultStored) {
            return;
        }
        synchronized (this) {
            if (defaultStored) {
                return;
            }
            databaseConfigService.insertIfMissing(CONFIG_KEY, serialize(defaults), "yaml");
            defaultStored = true;
        }
    }

    private FooterConfigView normalize(FooterConfigView config) throws BusinessException {
        if (config == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Footer configuration is required");
        }
        String disclaimerZh = bounded(config.disclaimerZh(), 20_000, "Chinese disclaimer");
        String disclaimerEn = bounded(config.disclaimerEn(), 20_000, "English disclaimer");
        String icp = bounded(config.icp(), 128, "ICP filing number");
        List<FooterColumnView> columns = normalizeColumns(config.columns());
        List<FooterSupportButton> supportButtons;
        List<FooterRightSidebarBlock> rightSidebarBlocks;
        if (config.rightSidebarBlocks() != null) {
            rightSidebarBlocks = normalizeRightSidebarBlocks(config.rightSidebarBlocks());
            supportButtons = config.supportButtons() == null
                    ? List.of()
                    : normalizeSupportButtons(config.supportButtons());
        } else {
            supportButtons = normalizeSupportButtons(config.supportButtons());
            rightSidebarBlocks = synthesizeRightSidebarBlocks(supportButtons);
        }
        return new FooterConfigView(
                disclaimerZh,
                disclaimerEn,
                audience(config.disclaimerAudience(), FooterAudience.AUTHENTICATED),
                icp,
                audience(config.icpAudience(), FooterAudience.AUTHENTICATED),
                columns,
                audience(config.columnsAudience(), FooterAudience.AUTHENTICATED),
                audience(config.timeAudience(), FooterAudience.AUTHENTICATED),
                audience(config.loginAudience(), FooterAudience.AUTHENTICATED),
                audience(config.buildInfoAudience(), FooterAudience.MODERATOR),
                normalizeMetricSettings(config.performanceMetrics()),
                supportButtons,
                rightSidebarBlocks
        );
    }

    private List<FooterRightSidebarBlock> defaultRightSidebarBlocks() {
        return List.of(new FooterRightSidebarBlock(
                FooterRightSidebarBlockType.BADGE,
                "afdian",
                "",
                "在爱发电支持我们",
                "Support us on Afdian",
                "https://ifdian.net/a/Ghost_chu",
                List.of()
        ));
    }

    private List<FooterRightSidebarBlock> synthesizeRightSidebarBlocks(List<FooterSupportButton> supportButtons) {
        if (supportButtons == null || supportButtons.isEmpty()) {
            return List.of();
        }
        List<FooterRightSidebarBlock> blocks = new ArrayList<>(supportButtons.size());
        for (FooterSupportButton button : supportButtons) {
            if (AFDIAN_ICON_URL.equals(button.iconUrl())) {
                blocks.add(new FooterRightSidebarBlock(
                        FooterRightSidebarBlockType.BADGE,
                        "afdian",
                        "",
                        button.labelZh(),
                        button.labelEn(),
                        button.href(),
                        List.of()
                ));
            } else {
                blocks.add(new FooterRightSidebarBlock(
                        FooterRightSidebarBlockType.BADGE,
                        "custom",
                        button.iconUrl(),
                        button.labelZh(),
                        button.labelEn(),
                        button.href(),
                        List.of()
                ));
            }
        }
        return List.copyOf(blocks);
    }

    private List<FooterRightSidebarBlock> normalizeRightSidebarBlocks(List<FooterRightSidebarBlock> blocks)
            throws BusinessException {
        if (blocks.size() > MAX_RIGHT_SIDEBAR_BLOCKS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "最多添加 " + MAX_RIGHT_SIDEBAR_BLOCKS + " 个右侧边栏区块");
        }
        List<FooterRightSidebarBlock> normalized = new ArrayList<>(blocks.size());
        for (FooterRightSidebarBlock block : blocks) {
            if (block == null || block.type() == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "请指定右侧边栏区块类型");
            }
            switch (block.type()) {
                case BADGE -> {
                    String preset = bounded(block.badgePreset(), 64, "Badge preset");
                    if (!preset.isEmpty() && !ALLOWED_BADGE_PRESETS.contains(preset)) {
                        throw new BusinessException(HttpStatus.BAD_REQUEST, "不支持的内置 Badge 类型");
                    }
                    String iconUrl = bounded(block.iconUrl(), 2048, "Badge image");
                    if (preset.isEmpty() || "custom".equals(preset)) {
                        preset = "custom";
                        validateButtonUrl(iconUrl);
                    } else {
                        iconUrl = "";
                    }
                    String zh = bounded(block.labelZh(), 100, "Chinese badge label");
                    String en = bounded(block.labelEn(), 100, "English badge label");
                    if (zh.isBlank() && en.isBlank()) {
                        throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写 Badge 图片说明");
                    }
                    String href = bounded(block.href(), 2048, "Badge link");
                    validateLinkUrl(href);
                    normalized.add(new FooterRightSidebarBlock(
                            FooterRightSidebarBlockType.BADGE, preset, iconUrl, zh, en, href, List.of()));
                }
                case ICON_ROW -> {
                    List<FooterRightSidebarIconItem> items = block.items();
                    if (items == null || items.isEmpty()) {
                        throw new BusinessException(HttpStatus.BAD_REQUEST, "图标行至少需要添加一个小图标");
                    }
                    if (items.size() > MAX_ICONS_PER_ROW) {
                        throw new BusinessException(HttpStatus.BAD_REQUEST,
                                "每行最多添加 " + MAX_ICONS_PER_ROW + " 个小图标");
                    }
                    List<FooterRightSidebarIconItem> normalizedItems = new ArrayList<>(items.size());
                    for (FooterRightSidebarIconItem item : items) {
                        if (item == null) {
                            throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写小图标内容");
                        }
                        String icon = bounded(item.icon(), 64, "Icon key");
                        if (!icon.isEmpty() && !ALLOWED_ICON_KEYS.contains(icon)) {
                            throw new BusinessException(HttpStatus.BAD_REQUEST, "不支持的内置小图标类型");
                        }
                        String iconUrl = bounded(item.iconUrl(), 2048, "Custom icon URL");
                        if (icon.isEmpty() || "custom".equals(icon)) {
                            icon = "custom";
                            validateButtonUrl(iconUrl);
                        } else {
                            iconUrl = "";
                        }
                        String zh = bounded(item.labelZh(), 100, "Chinese icon label");
                        String en = bounded(item.labelEn(), 100, "English icon label");
                        if (zh.isBlank() && en.isBlank()) {
                            throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写小图标说明");
                        }
                        String href = bounded(item.href(), 2048, "Icon link");
                        validateLinkUrl(href);
                        normalizedItems.add(new FooterRightSidebarIconItem(icon, iconUrl, zh, en, href));
                    }
                    normalized.add(new FooterRightSidebarBlock(
                            FooterRightSidebarBlockType.ICON_ROW, "", "", "", "", "", List.copyOf(normalizedItems)));
                }
                case TEXT -> {
                    String zh = bounded(block.labelZh(), 500, "Chinese sidebar text");
                    String en = bounded(block.labelEn(), 500, "English sidebar text");
                    if (zh.isBlank() && en.isBlank()) {
                        throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写文字内容");
                    }
                    String href = bounded(block.href(), 2048, "Text link");
                    if (!href.isBlank()) {
                        validateLinkUrl(href);
                    }
                    normalized.add(new FooterRightSidebarBlock(
                            FooterRightSidebarBlockType.TEXT, "", "", zh, en, href, List.of()));
                }
            }
        }
        return List.copyOf(normalized);
    }

    private void validateLinkUrl(String value) throws BusinessException {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请使用有效的站内路径、HTTP(S) 或 mailto: 地址");
        }
        if (value.startsWith("mailto:")) {
            String addr = value.substring("mailto:".length());
            if (addr.isBlank() || addr.chars().anyMatch(ch -> ch <= 0x20 || ch == 0x7f) || !addr.contains("@")) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "请使用有效的邮箱链接地址");
            }
            return;
        }
        validateButtonUrl(value);
    }

    private List<FooterSupportButton> defaultSupportButtons() {
        return List.of(new FooterSupportButton("在爱发电支持我们", "Support us on Afdian",
                "https://ifdian.net/a/Ghost_chu", "/img/afdian-support.svg"));
    }

    private List<FooterSupportButton> normalizeSupportButtons(List<FooterSupportButton> buttons)
            throws BusinessException {
        if (buttons == null) return defaultSupportButtons();
        if (buttons.size() > 12) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "最多添加 12 个支持按钮");
        }
        List<FooterSupportButton> normalized = new ArrayList<>();
        for (FooterSupportButton button : buttons) {
            if (button == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写支持按钮内容");
            }
            String zh = bounded(button.labelZh(), 100, "Chinese button label");
            String en = bounded(button.labelEn(), 100, "English button label");
            String href = bounded(button.href(), 2048, "Button link");
            String icon = bounded(button.iconUrl(), 2048, "Button icon");
            if (zh.isBlank() && en.isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "请填写按钮图片说明");
            }
            validateButtonUrl(href);
            validateButtonUrl(icon);
            normalized.add(new FooterSupportButton(zh, en, href, icon));
        }
        return List.copyOf(normalized);
    }

    private void validateButtonUrl(String value) throws BusinessException {
        try {
            URI uri = URI.create(value);
            boolean internal = value.startsWith("/") && !value.startsWith("//");
            boolean external = ("https".equalsIgnoreCase(uri.getScheme())
                    || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
            if (value.contains("\\") || (!internal && !external)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请使用有效的站内路径或 HTTP(S) 地址");
        }
    }

    private List<FooterColumnView> normalizeColumns(List<FooterColumnView> columns)
            throws BusinessException {
        if (columns == null || columns.isEmpty()) {
            return List.of();
        }
        if (columns.size() > MAX_COLUMNS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "At most " + MAX_COLUMNS + " footer columns are allowed");
        }
        List<FooterColumnView> normalized = new ArrayList<>(columns.size());
        for (FooterColumnView column : columns) {
            if (column == null) continue;
            String titleZh = bounded(column.titleZh(), 100, "Chinese column title");
            String titleEn = bounded(column.titleEn(), 100, "English column title");
            if (titleZh.isBlank() && titleEn.isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "A footer column must have a Chinese or English title");
            }
            List<FooterLinkView> links = normalizeLinks(column.links());
            normalized.add(new FooterColumnView(titleZh, titleEn, links));
        }
        return List.copyOf(normalized);
    }

    private List<FooterLinkView> normalizeLinks(List<FooterLinkView> links)
            throws BusinessException {
        if (links == null || links.isEmpty()) {
            return List.of();
        }
        if (links.size() > MAX_LINKS_PER_COLUMN) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "At most " + MAX_LINKS_PER_COLUMN + " links are allowed per footer column");
        }
        List<FooterLinkView> normalized = new ArrayList<>(links.size());
        for (FooterLinkView link : links) {
            if (link == null) continue;
            String labelZh = bounded(link.labelZh(), 100, "Chinese link label");
            String labelEn = bounded(link.labelEn(), 100, "English link label");
            String href = bounded(link.href(), 2_048, "Footer link");
            if (labelZh.isBlank() && labelEn.isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "A footer link must have a Chinese or English label");
            }
            validateHref(href);
            normalized.add(new FooterLinkView(labelZh, labelEn, href));
        }
        return List.copyOf(normalized);
    }

    private List<FooterMetricSetting> normalizeMetricSettings(List<FooterMetricSetting> settings) {
        Map<String, FooterMetricSetting> provided = new LinkedHashMap<>();
        if (settings != null) {
            for (FooterMetricSetting setting : settings) {
                if (setting == null || setting.key() == null) continue;
                provided.put(setting.key(), setting);
            }
        }
        List<FooterMetricSetting> normalized = new ArrayList<>(Metric.values().length);
        for (Metric metric : Metric.values()) {
            FooterMetricSetting setting = provided.get(metric.key());
            normalized.add(new FooterMetricSetting(
                    metric.key(),
                    setting == null || setting.enabled(),
                    setting == null
                            ? FooterAudience.ADMIN
                            : audience(setting.audience(), FooterAudience.ADMIN)
            ));
        }
        return List.copyOf(normalized);
    }

    private FooterAudience audience(FooterAudience audience, FooterAudience fallback) {
        return audience == null ? fallback : audience;
    }

    private String bounded(String value, int maxLength, String fieldName) throws BusinessException {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > maxLength) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    fieldName + " must not exceed " + maxLength + " characters");
        }
        return normalized;
    }

    private void validateHref(String href) throws BusinessException {
        if (href.isBlank() || href.startsWith("//")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Footer links must use an internal path or an HTTP(S) URL");
        }
        if (href.startsWith("/")) {
            return;
        }
        try {
            URI uri = URI.create(href);
            if (!"http".equalsIgnoreCase(uri.getScheme())
                    && !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new IllegalArgumentException("Unsupported scheme");
            }
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Footer links must use an internal path or an HTTP(S) URL");
        }
    }

    private String serialize(FooterConfigView config) throws BusinessException {
        try {
            return objectMapper.writeValueAsString(config);
        } catch (Exception exception) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to serialize footer configuration");
        }
    }
}
