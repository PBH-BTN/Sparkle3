package com.ghostchu.btn.sparkle.service.btn;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BtnConfigCatalog {
    public enum ValueType {
        BOOLEAN,
        INTEGER,
        DECIMAL,
        ENDPOINT,
        URL,
        ALGORITHM,
        TEXT,
        LIST,
        TIME_ZONE,
        EMAIL,
        SECRET,
        CRON
    }

    public record Definition(
            String section,
            String field,
            String key,
            ValueType type,
            String defaultValue,
            Long min,
            Long max,
            boolean sensitive
    ) {
        public static Definition text(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.ENDPOINT,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition bool(
                String section,
                String field,
                boolean defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.BOOLEAN,
                    Boolean.toString(defaultValue),
                    null,
                    null,
                    false
            );
        }

        public static Definition integer(
                String section,
                String field,
                long defaultValue,
                long min,
                long max
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.INTEGER,
                    Long.toString(defaultValue),
                    min,
                    max,
                    false
            );
        }

        public static Definition cron(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.CRON,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition url(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.URL,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition algorithm(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.ALGORITHM,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition decimal(
                String section,
                String field,
                String defaultValue,
                long min,
                long max
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.DECIMAL,
                    defaultValue,
                    min,
                    max,
                    false
            );
        }

        public static Definition freeText(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.TEXT,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition list(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.LIST,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition timeZone(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.TIME_ZONE,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition email(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.EMAIL,
                    defaultValue,
                    null,
                    null,
                    false
            );
        }

        public static Definition secret(
                String section,
                String field,
                String defaultValue
        ) {
            return new Definition(
                    section,
                    field,
                    BtnConfigCatalog.key(section, field),
                    ValueType.SECRET,
                    defaultValue,
                    null,
                    null,
                    true
            );
        }
    }

    private static final List<Definition> DEFINITIONS = List.of(
            Definition.integer("protocol", "minProtocolVersion", 20, 1, 10_000),
            Definition.integer("protocol", "maxProtocolVersion", 20, 1, 10_000),

            Definition.integer("reconfigure", "interval", 3_600_000, 100, 86_400_000),
            Definition.integer("reconfigure", "randomInitialDelay", 600_000, 0, 86_400_000),

            Definition.text(
                    "syncBanHistory",
                    "endpoint",
                    "{rooturl}/ping/syncBanHistory"
            ),
            Definition.integer("syncBanHistory", "interval", 900_000, 100, 86_400_000),
            Definition.integer("syncBanHistory", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("syncBanHistory", "powCaptcha", false),
            Definition.bool("syncBanHistory", "repeatBanSuppression", false),
            Definition.integer("syncBanHistory", "repeatBanWindows", 5, 3, 100),
            Definition.integer("syncBanHistory", "repeatBanWindowMs", 900_000, 60_000, 86_400_000),
            Definition.integer("syncBanHistory", "repeatBanQuietMs", 3_600_000, 60_000, 604_800_000),
            Definition.integer("syncBanHistory", "replayWindowDays", 7, 1, 90),
            Definition.bool("syncBanHistory", "volumeRiskEnabled", false),
            Definition.integer("syncBanHistory", "volumeRiskThreshold", 10_000, 1, 10_000_000),
            Definition.list("syncBanHistory", "volumeRiskRecipientUids", ""),
            Definition.cron("syncBanHistory", "dataRetentionCron", "0 30 */2 * * *"),
            Definition.integer("retention", "cleanupBatchSize", 5_000, 100, 50_000),
            Definition.integer("retention", "cleanupMaxDurationMs", 28_800_000L, 60_000, 86_400_000L),
            Definition.integer("retention", "cleanupBatchDelayMs", 100, 0, 60_000),
            Definition.bool("retention", "cleanupIncludeCompressedChunks", false),
            Definition.bool("banReplaySuspension", "batchDetectionEnabled", false),
            Definition.integer("banReplaySuspension", "batchLimit", 150, 1, 1_000_000_000),
            Definition.bool("banReplaySuspension", "logDetectionEnabled", false),
            Definition.integer("banReplaySuspension", "logLimit", 12_000, 1, 1_000_000_000),
            Definition.integer("banReplaySuspension", "banDurationMs", 259_200_000L, 1, 31_536_000_000L),
            Definition.freeText("banReplaySuspension", "emailSubject", "Sparkle BTN 应用已停用 / Application suspended"),
            Definition.freeText("banReplaySuspension", "emailBody", """
                    {{recipientName}}，您好：

                    您的 BTN 应用 {{appId}} 因重传超过上限，已停止接收上报，将于 {{unbanAt}} 自动恢复。该应用仍可获取规则和查询数据。
                    最近 {{windowDays}} 个 UTC 日捕捉到 {{replayBatches}} 次重传，共 {{replayLogs}} 条重传日志。
                    请检查客户端为何反复提交已上报的封禁日志。

                    Your BTN application {{appId}} has been suspended from submitting data because it exceeded a replay limit.
                    Submissions are paused until {{unbanAt}}. The application can still fetch rules and query data.
                    In the last {{windowDays}} UTC days, {{replayBatches}} submissions contained {{replayLogs}} replayed logs.
                    Check why the client is resending previously reported bans.
                    """.stripTrailing()),

            Definition.text("syncSwarm", "endpoint", "{rooturl}/ping/syncSwarm"),
            Definition.integer("syncSwarm", "interval", 900_000, 100, 86_400_000),
            Definition.integer("syncSwarm", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("syncSwarm", "powCaptcha", false),
            Definition.integer(
                    "syncSwarm",
                    "dataRetentionTime",
                    259_200_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.cron("syncSwarm", "dataRetentionCron", "0 0 */2 * * *"),
            Definition.bool("syncSwarm", "volumeRiskEnabled", false),
            Definition.integer("syncSwarm", "volumeRiskThreshold", 100_000, 1, 10_000_000),
            Definition.list("syncSwarm", "volumeRiskRecipientUids", ""),

            Definition.text(
                    "ruleIpDenylist",
                    "endpoint",
                    "{rooturl}/ping/ruleIpDenylist"
            ),
            Definition.integer("ruleIpDenylist", "interval", 600_000, 100, 86_400_000),
            Definition.integer("ruleIpDenylist", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("ruleIpDenylist", "powCaptcha", false),

            Definition.text(
                    "ruleIpAllowlist",
                    "endpoint",
                    "{rooturl}/ping/ruleIpAllowlist"
            ),
            Definition.integer("ruleIpAllowlist", "interval", 600_000, 100, 86_400_000),
            Definition.integer("ruleIpAllowlist", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("ruleIpAllowlist", "powCaptcha", false),

            Definition.bool("ruleIpPermissivelist", "enabled", true),
            Definition.text(
                    "ruleIpPermissivelist",
                    "endpoint",
                    "{rooturl}/ping/ruleIpPermissivelist"
            ),
            Definition.integer("ruleIpPermissivelist", "interval", 600_000, 100, 86_400_000),
            Definition.integer("ruleIpPermissivelist", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("ruleIpPermissivelist", "powCaptcha", false),

            Definition.text(
                    "rulePeerIdentity",
                    "endpoint",
                    "{rooturl}/ping/rulePeerIdentity"
            ),
            Definition.integer("rulePeerIdentity", "interval", 2_700_000, 100, 86_400_000),
            Definition.integer("rulePeerIdentity", "randomInitialDelay", 15_000, 0, 86_400_000),
            Definition.bool("rulePeerIdentity", "powCaptcha", false),

            Definition.text("heartbeat", "endpoint", "{rooturl}/ping/heartbeat"),
            Definition.integer("heartbeat", "interval", 1_800_000, 100, 86_400_000),
            Definition.integer("heartbeat", "randomInitialDelay", 3_000, 0, 86_400_000),
            Definition.bool("heartbeat", "powCaptcha", false),
            Definition.bool("heartbeat", "multiIf", true),
            Definition.integer(
                    "heartbeat",
                    "cleanupBefore",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.cron("heartbeat", "cleanupCron", "0 0 0 * * *"),
            Definition.bool("heartbeat", "volumeRiskEnabled", false),
            Definition.integer("heartbeat", "volumeRiskThreshold", 10, 1, 10_000_000),
            Definition.integer("heartbeat", "volumeRiskLookbackMs", 86_400_000, 1, 31_536_000_000L),
            Definition.list("heartbeat", "volumeRiskRecipientUids", ""),
            Definition.bool("heartbeat", "volumeRiskAutoBanEnabled", false),
            Definition.integer("heartbeat", "volumeRiskBanDurationMs", 259_200_000L, 1, 31_536_000_000L),
            Definition.freeText("heartbeat", "volumeRiskBanSubject", "BTN 应用已暂停上报 / BTN submissions suspended"),
            Definition.freeText("heartbeat", "volumeRiskBanBody", """
                    你的 BTN 应用 {{appId}} 在最近 {{lookback}} 内有 {{ipCount}} 个不同的心跳来源 IP，超过了 {{threshold}} 个 IP 的限制。
                    该应用已暂停上报，将于 {{unbanAt}} 自动恢复。请检查是否有多台设备共用该应用的凭据。

                    Your BTN app {{appId}} sent heartbeats from {{ipCount}} unique IPs in the last {{lookback}}, exceeding the limit of {{threshold}}.
                    Submissions are paused until {{unbanAt}}. Check whether multiple devices share this app’s credentials.

                    心跳来源 IP（最多 30 个）/ Heartbeat IPs (up to 30)
                    {{ipList}}
                    """.stripTrailing()),


            Definition.text("queryIp", "endpoint", "{rooturl}/ping/queryIp"),
            Definition.text(
                    "queryIp",
                    "iframeEndpoint",
                    "{rooturl}/ping/queryIp/widget"
            ),
            Definition.bool("queryIp", "powCaptcha", false),
            Definition.text("queryIp", "lookupEndpoint", "{rooturl}/ping/queryIp/lookup"),
            Definition.text("queryIp", "commentsEndpoint", "{rooturl}/ping/queryIp/comments"),
            Definition.text("queryIp", "commentCountsEndpoint", "{rooturl}/ping/queryIp/commentCounts"),
            Definition.bool("queryIp", "commentCountPowCaptcha", false),
            Definition.integer("queryIp", "commentCountRequestsPerMinute", 12, 1, 600),
            Definition.integer("queryIp", "commentCountCacheSeconds", 300, 1, 86400),

            Definition.url("rootUrls", "rootUrl", "https://sparkle.pbh-btn.com"),
            Definition.url("rootUrls", "chnRootUrl", "https://sparkle.ghostchu.com"),
            Definition.bool("rootUrls", "autoRouteEnabled", true),
            Definition.list("rootUrls", "chnRouteIsps", "移动"),
            Definition.list("rootUrls", "chnRouteProvinces", "福建,江苏,浙江,四川,重庆,河南,湖北"),

            Definition.text(
                    "captchaPow",
                    "endpoint",
                    "{rooturl}/ping/captcha/createSession"
            ),
            Definition.integer("captchaPow", "difficultyBits", 6, 1, 64),
            Definition.algorithm("captchaPow", "algorithm", "SHA-256"),

            Definition.list(
                    "queryIpStatistics",
                    "includeModules",
                    "com.ghostchu.peerbanhelper.module.impl.rule.ProgressCheatBlocker,"
                            + "com.ghostchu.peerbanhelper.module.impl.rule.MultiDialingBlocker,"
                            + "com.ghostchu.peerbanhelper.module.impl.rule.AutoRangeBan,"
                            + "com.ghostchu.peerbanhelper.module.impl.rule.BtnNetworkOnline"
            ),
            Definition.integer(
                    "queryIpStatistics",
                    "bansCountingDuration",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.integer(
                    "queryIpStatistics",
                    "swarmsCountingDuration",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.integer(
                    "queryIpStatistics",
                    "heartbeatQueryDuration",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.integer(
                    "queryIpStatistics",
                    "trafficMeasureDuration",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.integer(
                    "queryIpStatistics",
                    "torrentsCountingDuration",
                    604_800_000,
                    60_000,
                    31_536_000_000L
            ),

            Definition.decimal(
                    "rankingWeights",
                    "sentTrafficOtherAck",
                    "20",
                    0,
                    1_000_000
            ),
            Definition.decimal(
                    "rankingWeights",
                    "sentTrafficSelfReport",
                    "10",
                    0,
                    1_000_000
            ),
            Definition.decimal(
                    "rankingWeights",
                    "receivedTrafficOtherAck",
                    "5",
                    0,
                    1_000_000
            ),
            Definition.decimal(
                    "rankingWeights",
                    "receivedTrafficSelfReport",
                    "1",
                    0,
                    1_000_000
            ),

            Definition.integer("banRanking", "ipv4Prefix", 24, 8, 32),
            Definition.integer("banRanking", "ipv6Prefix", 56, 32, 128),

            Definition.integer(
                    "userIpWarning",
                    "duration",
                    1_209_600_000,
                    60_000,
                    31_536_000_000L
            ),
            Definition.cron("userIpWarning", "cron", "-"),

            Definition.secret("measure", "globalpingToken", "foobar"),

            Definition.integer(
                    "security",
                    "zipBombThreshold",
                    33_554_432,
                    1_024,
                    1_073_741_824
            ),

            Definition.bool("userappAutoAccount", "allowRegister", true),
            Definition.bool("userappAutoAccount", "allowLogin", true),
            Definition.integer(
                    "userappAutoAccount",
                    "holderUid",
                    16_402,
                    1,
                    9_007_199_254_740_991L
            ),

            Definition.cron(
                    "banHistory",
                    "refreshModuleNameCacheCron",
                    "0 0 */2 * * *"
            ),
            Definition.timeZone("points", "timeZone", "Asia/Shanghai"),
            Definition.integer("points", "batchCommitChunkSize", 100, 10, 1_000),
            Definition.integer("points", "dailyClaimBitmapTtlHours", 48, 24, 168),
            Definition.integer("points", "appTouchBucketSeconds", 120, 30, 3_600),

            Definition.email("versionAlert", "fromAddress", "sparkle@pbh-btn.com"),
            Definition.freeText("versionAlert", "fromName", "SparkleBTN 系统通知"),

            Definition.email("userContactEmail", "fromAddress", "sparkle@pbh-btn.com"),
            Definition.freeText("userContactEmail", "fromName", "Sparkle BTN 用户邮件"),

            Definition.freeText("userAvatar", "cacheDirectory", "data/avatar-cache"),
            Definition.integer(
                    "userAvatar",
                    "cacheDuration",
                    2_592_000_000L,
                    60_000,
                    31_536_000_000L
            ),
            Definition.cron("userAvatar", "cleanupCron", "0 30 4 * * *"),

            Definition.integer("torrentCache", "torrentMetaTtlSeconds", 600, 30, 86_400),
            Definition.bool("torrentCache", "torrentAdmitFilterEnabled", true),
            Definition.integer("torrentCache", "torrentAdmitBucketSeconds", 300, 60, 3_600),
            Definition.integer("torrentCache", "torrentAdmitTtlSeconds", 600, 60, 7_200),

            Definition.integer("userappAuthCache", "userappAuthTtlSeconds", 60, 5, 3_600),
            Definition.integer("userappAuthCache", "userappAuthNegativeTtlSeconds", 10, 0, 300),
            Definition.integer("userappAuthCache", "userappLastSeenBatchSize", 500, 50, 5_000),

            Definition.bool("clientDiscoveryCache", "clientDiscoveryBloomFilterEnabled", true),
            Definition.integer("clientDiscoveryCache", "clientDiscoveryBloomFilterTtlSeconds", 86_400, 300, 604_800),

            Definition.integer("ruleSnapshotCache", "ruleSnapshotTtlSeconds", 30, 0, 3_600)
    );

    private static final Map<String, Definition> BY_KEY;
    private static final List<String> KEYS;

    static {
        Map<String, Definition> byKey = new LinkedHashMap<>();
        for (Definition definition : DEFINITIONS) {
            Definition previous = byKey.put(definition.key(), definition);
            if (previous != null) {
                throw new IllegalStateException("Duplicate BTN config key: " + definition.key());
            }
        }
        BY_KEY = Map.copyOf(byKey);
        KEYS = List.copyOf(byKey.keySet());
    }

    private BtnConfigCatalog() {
    }

    public static List<Definition> definitions() {
        return DEFINITIONS;
    }

    public static List<String> keys() {
        return KEYS;
    }

    public static Definition definition(String key) {
        return BY_KEY.get(key);
    }

    public static String key(String section, String field) {
        String prefix = switch (section) {
            case "protocol" -> "sparkle.ping.config";
            case "reconfigure" -> "sparkle.ping.reconfigure";
            case "syncBanHistory" -> "sparkle.ping.sync-banhistory";
            case "banReplaySuspension" -> "sparkle.ping.sync-banhistory.replay-suspension";
            case "syncSwarm" -> "sparkle.ping.sync-swarm";
            case "ruleIpDenylist" -> "sparkle.ping.rule-ip-denylist";
            case "ruleIpAllowlist" -> "sparkle.ping.rule-ip-allowlist";
            case "ruleIpPermissivelist" -> "sparkle.ping.rule-ip-permissivelist";
            case "rulePeerIdentity" -> "sparkle.ping.rule-peer-identity";
            case "heartbeat" -> "sparkle.ping.heartbeat";
            case "queryIp" -> "sparkle.ping.query-ip";
            case "rootUrls" -> "sparkle";
            case "captchaPow" -> "sparkle.captcha.pow";
            case "queryIpStatistics" -> "sparkle.query.query-ip";
            case "rankingWeights" -> "sparkle.ranking.weight.user-swarm-statistics";
            case "banRanking" -> "sparkle.ranking.ban";
            case "userIpWarning" -> "sparkle.admin.user-ip-warning";
            case "measure" -> "sparkle.measure";
            case "measurePrefix" -> "sparkle.measure.prefix-length";
            case "security" -> "sparkle.security";
            case "userappAutoAccount" -> "sparkle.userapp.auto-account";
            case "banHistory" -> "sparkle.banhistory";
            case "retention" -> "sparkle.retention";
            case "points" -> "sparkle.points";
            case "versionAlert" -> "sparkle.version-alert";
            case "userContactEmail" -> "sparkle.user-contact-email";
            case "userAvatar" -> "sparkle.user-avatar";
            case "torrentCache" -> "sparkle.cache.torrent";
            case "userappAuthCache" -> "sparkle.cache.userapp-auth";
            case "clientDiscoveryCache" -> "sparkle.cache.client-discovery";
            case "ruleSnapshotCache" -> "sparkle.cache.rule-snapshot";
            default -> throw new IllegalArgumentException("Unknown BTN config section: " + section);
        };
        return prefix + "." + fieldToKey(field);
    }

    private static String fieldToKey(String field) {
        return field.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase();
    }
}
