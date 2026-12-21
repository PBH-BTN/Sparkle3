package com.ghostchu.btn.sparkle.constants;

import lombok.Getter;

@Getter
public enum RedisKeyConstant {
    IP_TAGS("sparkle:ip-tags:v1:"),
    BAN_RANKING("sparkle:admin:ban-ranking:v1:"),
    CAREER_SNAPSHOT("sparkle:career:snapshot:v2"),
    CAREER_REPORTED("sparkle:career:reported:v1"),
    MAIL_UNSUBSCRIBE("sparkle:mail:unsubscribe"),
    APP_CONFIG_VALUES("sparkle:config:values"),
    RULE_IP_DENYLIST_VERSION("sparkle:rule:ip_denylist:version"),
    RULE_IP_DENYLIST_VALUE("sparkle:rule:ip_denylist:value"),
    RULE_IP_ALLOWLIST_VERSION("sparkle:rule:ip_allowlist:version"),
    RULE_IP_ALLOWLIST_VALUE("sparkle:rule:ip_allowlist:value"),
    ANALYSE_UNTRUSTED_VOTE_VERSION("sparkle:analyse:untrusted_vote:version"),
    ANALYSE_UNTRUSTED_VOTE_VALUE("sparkle:analyse:untrusted_vote:value"),
    ANALYSE_OVER_DOWNLOAD_VOTE_VERSION("sparkle:analyse:over_download:version"),
    ANALYSE_OVER_DOWNLOAD_VOTE_VALUE("sparkle:analyse:over_download:value"),
    ANALYSE_CONCURRENT_DOWNLOAD_VERSION("sparkle:analyse:concurrent_download:version"),
    ANALYSE_CONCURRENT_DOWNLOAD_VALUE("sparkle:analyse:concurrent_download:value"),
    ANALYSE_MASS_DOWNLOAD_VERSION("sparkle:analyse:mass_download:version"),
    ANALYSE_MASS_DOWNLOAD_VALUE("sparkle:analyse:mass_download:value"),
    ANALYSE_RANDOM_IDENTITY_VERSION("sparkle:analyse:random_identity:version"),
    ANALYSE_RANDOM_IDENTITY_VALUE("sparkle:analyse:random_identity:value"),
    ANALYSE_RAIN000_IDENTITY_VERSION("sparkle:analyse:rain000_identity:version"),
    ANALYSE_RAIN000_IDENTITY_VALUE("sparkle:analyse:rain000_identity:value"),
    ANALYSE_GOPEEDDEV_IDENTITY_VERSION("sparkle:analyse:gopeeddev_identity:version"),
    ANALYSE_GOPEEDDEV_IDENTITY_VALUE("sparkle:analyse:gopeeddev_identity:value"),
    ANALYSE_DATACENTER_HIGH_RISK_IDENTITY_VERSION("sparkle:analyse:datacenter_high_risk_identity:version"),
    ANALYSE_DATACENTER_HIGH_RISK_IDENTITY_VALUE("sparkle:analyse:datacenter_high_risk_identity:value"),
    ANALYSE_GEOIP_CITY_BLACKLIST_VERSION("sparkle:analyse:geoip_city_blacklist:version"),
    ANALYSE_GEOIP_CITY_BLACKLIST_VALUE("sparkle:analyse:geoip_city_blacklist:value"),
    ANALYSE_GEOIP_PERMISSIVE_VERSION("sparkle:analyse:geoip_permissive:version"),
    ANALYSE_GEOIP_PERMISSIVE_VALUE("sparkle:analyse:geoip_permissive:value"),
    ANALYSE_BTN_BYPASS_USERAPPS_VERSION("sparkle:analyse:btn_bypass_userapps:version"),
    ANALYSE_BTN_BYPASS_USERAPPS_VALUE("sparkle:analyse:btn_bypass_userapps:value"),
    ANALYSE_BTN_BYPASS_USERAPPS_OWNERS("sparkle:analyse:btn_bypass_userapps:owners"),
    STATS_BANHISTORY_ALLTIME("sparkle:stats:banhistory:alltime"),
    STATS_BANHISTORY_30DAYS("sparkle:stats:banhistory:30days"),
    STATS_BANHISTORY_14DAYS("sparkle:stats:banhistory:14days"),
    STATS_BANHISTORY_7DAYS("sparkle:stats:banhistory:7days"),
    STATS_BANHISTORY_24HOURS("sparkle:stats:banhistory:24hours"),
    STATS_SWARMTRACKER_ALLTIME("sparkle:stats:swarmtracker:alltime"),
    STATS_SWARMTRACKER_30DAYS("sparkle:stats:swarmtracker:30days"),
    STATS_SWARMTRACKER_14DAYS("sparkle:stats:swarmtracker:14days"),
    STATS_SWARMTRACKER_7DAYS("sparkle:stats:swarmtracker:7days"),
    STATS_SWARMTRACKER_24HOURS("sparkle:stats:swarmtracker:24hours"),
    STATS_USERAPP_ALLTIME("sparkle:stats:userapp:alltime"),
    STATS_USERAPP_30DAYS("sparkle:stats:userapp:30days"),
    STATS_USERAPP_14DAYS("sparkle:stats:userapp:14days"),
    STATS_USERAPP_7DAYS("sparkle:stats:userapp:7days"),
    STATS_USERAPP_24HOURS("sparkle:stats:userapp:24hours"),
    STATS_TORRENT_ALLTIME("sparkle:stats:torrent:alltime"),
    STATS_TORRENT_30DAYS("sparkle:stats:torrent:30days"),
    STATS_TORRENT_14DAYS("sparkle:stats:torrent:14days"),
    STATS_TORRENT_7DAYS("sparkle:stats:torrent:7days"),
    STATS_TORRENT_24HOURS("sparkle:stats:torrent:24hours"),
    ADMIN_USER_IP_HEARTBEAT_WARNING_LIST("sparkle:admin:user:ip_heartbeat_warning_list"),
    GEOIP_CATALOG_FINGERPRINT("sparkle:geoip:catalog:v1:fingerprint"),
    GEOIP_CATALOG_COUNTRIES("sparkle:geoip:catalog:v1:countries"),
    GEOIP_CATALOG_ISPS("sparkle:geoip:catalog:v1:isps"),
    GEOIP_CATALOG_NET_TYPES("sparkle:geoip:catalog:v1:net_types"),
    GEOIP_CATALOG_ASN_ORG("sparkle:geoip:catalog:v1:asn_org"),
    GEOIP_CATALOG_ASN_RANKED("sparkle:geoip:catalog:v1:asn_ranked"),
    GEOIP_CATALOG_WORLD_CITY("sparkle:geoip:catalog:v1:world_city"),
    GEOIP_CATALOG_WORLD_CITY_COUNTRY_PREFIX("sparkle:geoip:catalog:v1:world_cities:");

    private final String key;

    RedisKeyConstant(String key) {
        this.key = key;
    }

}
