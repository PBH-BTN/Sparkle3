package com.ghostchu.btn.sparkle.mq;

/**
 * Canonical Sparkle3 RocketMQ topic suffixes (RocketMQ requires {@code [a-zA-Z0-9_%|-]} only).
 */
public final class SparkleMqTopics {
    private SparkleMqTopics() {
    }

    public static final String BTN_CATALOG_IMPORT = "btn_catalog_import";
    public static final String BTN_SWARM_INGEST = "btn_swarm_ingest";
    public static final String BTN_BAN_INGEST = "btn_ban_ingest";
    public static final String BTN_CLIENT_DISCOVERY = "btn_client_discovery";
    public static final String BTN_SWARM_PLUGIN_EVENT = "btn_swarm_plugin_event";
    public static final String BTN_POINTS_AWARD = "btn_points_award";
    public static final String BTN_REPORT_VOLUME = "btn_report_volume";
    public static final String BTN_VERSION_ALERT = "btn_version_alert";
    public static final String BTN_IP_TAG_REFRESH = "btn_ip_tag_refresh";
    public static final String MAIL_DISPATCH = "mail_dispatch";
    public static final String SIGNATURE_RENDER_REFRESH = "signature_render_refresh";
}
