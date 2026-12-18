package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper.HeartbeatIpCount;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.mail.PlainTextMailTemplate;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.Limit;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@Service
public class BtnReportVolumeService {
    private static final int QUEUE_LIMIT = 100_000;
    private static final int DELIVERY_DELAY = 5_000;
    private static final int DELIVERY_BATCH_SIZE = 100;
    static final String HEARTBEAT_SCAN_MODULE = "btn-heartbeat-ip-scan";
    private static final int SCAN_BATCH_SIZE = 500;
    private static final DefaultRedisScript<Long> QUEUE_HEARTBEATS = new DefaultRedisScript<>("""
            local queued = 0
            for i = 2, #KEYS do
                if redis.call('EXISTS', KEYS[i]) == 0 then
                    if redis.call('XLEN', KEYS[1]) >= tonumber(ARGV[4]) then return -1 end
                    redis.call('XADD', KEYS[1], '*', 'application', ARGV[2*i+2], 'count', ARGV[2*i+3],
                            'window', ARGV[1], 'threshold', ARGV[2], 'observed_at', ARGV[3], 'metric', 'unique_ips')
                    redis.call('PSETEX', KEYS[i], ARGV[5], '1')
                    queued = queued + 1
                end
            end
            return queued
            """, Long.class);
    private static final DefaultRedisScript<Long> COUNT_REPORT = counterScript();
    private static final DefaultRedisScript<Long> TRIM_DELIVERED = new DefaultRedisScript<>(
            "return redis.call('XTRIM', KEYS[1], 'MINID', ARGV[1]) + redis.call('XDEL', KEYS[1], ARGV[1])",
            Long.class);

    private final BtnRuntimeConfigService config;
    private final RedisTemplate<String, String> redis;
    private final IUserappService apps;
    private final IUserService users;
    private final UserMessageService messages;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final UserAppsHeartbeatMapper heartbeats;
    private final AtomicLong nextWarning = new AtomicLong();

    public BtnReportVolumeService(BtnRuntimeConfigService config,
                                  @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                                  IUserappService apps, IUserService users, UserMessageService messages,
                                  JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                                  UserAppsHeartbeatMapper heartbeats) {
        this.config = config;
        this.redis = redis;
        this.apps = apps;
        this.users = users;
        this.messages = messages;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.heartbeats = heartbeats;
    }

    private static DefaultRedisScript<Long> counterScript() {
        var script = new DefaultRedisScript<Long>();
        script.setLocation(new ClassPathResource("redis/btn-report-volume.lua"));
        script.setResultType(Long.class);
        return script;
    }

    public void record(Module module, long appId, int rows) {
        if (module == Module.HEARTBEAT || rows <= 0 || !config.booleanValue(module.section, "volumeRiskEnabled")
                || config.text(module.section, "volumeRiskRecipientUids").isBlank()) {
            return;
        }
        long window = config.reportingWindowMillis(module.section);
        long threshold = config.longValue(module.section, "volumeRiskThreshold");
        String appKey = module.prefix() + ":" + appId + ":" + window + ":" + threshold;
        try {
            Long result = redis.execute(COUNT_REPORT, List.of(appKey + ":time", appKey + ":total",
                            appKey + ":cooldown", module.stream()), Long.toString(window), Long.toString(threshold),
                    Integer.toString(rows), Long.toString(appId), Integer.toString(QUEUE_LIMIT));
            if (Objects.equals(result, -1L)) {
                warn("pending alert queue is full");
            }
        } catch (RuntimeException exception) {
            warn(exception.getClass().getSimpleName());
        }
    }

    public void scanHeartbeatIps() {
        Module module = Module.HEARTBEAT;
        boolean notifyStaff = config.booleanValue(module.section, "volumeRiskEnabled")
                && !config.text(module.section, "volumeRiskRecipientUids").isBlank();
        boolean autoBan = config.booleanValue(module.section, "volumeRiskAutoBanEnabled");
        if (!notifyStaff && !autoBan) {
            MonitoredTaskOutcome.skipped("No heartbeat IP checks enabled");
            return;
        }
        long window = config.longValue(module.section, "volumeRiskLookbackMs");
        long cooldown = config.reportingWindowMillis(module.section);
        long banDuration = autoBan ? config.longValue(module.section, "volumeRiskBanDurationMs") : 0;
        String subject = autoBan ? config.text(module.section, "volumeRiskBanSubject") : "";
        String body = autoBan ? config.text(module.section, "volumeRiskBanBody") : "";
        long threshold = config.longValue(module.section, "volumeRiskThreshold");
        OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime start = end.minus(Duration.ofMillis(window));
        Long afterAppId = null;
        boolean handled = false;
        while (true) {
            Long cursor = afterAppId;
            var batch = transactions.execute(status -> {
                var rows = heartbeats.scanExcessiveHeartbeatIps(start, end, threshold, cursor, SCAN_BATCH_SIZE,
                        window, banDuration);
                if (autoBan) {
                    for (var row : rows) {
                        notifyOwner(row, window, threshold, banDuration, subject, body);
                    }
                }
                return rows;
            });
            if (batch == null || batch.isEmpty()) {
                break;
            }
            handled |= autoBan;
            if (notifyStaff) {
                try {
                    handled |= queueHeartbeatAlerts(batch, window, threshold, end, cooldown);
                } catch (RuntimeException exception) {
                    if (!autoBan) {
                        throw exception;
                    }
                    // Redis delivery failures must not prevent later batches from being suspended.
                    warn(exception.getClass().getSimpleName());
                    MonitoredTaskOutcome.failure("Unable to queue heartbeat IP alerts");
                }
            }
            if (batch.size() < SCAN_BATCH_SIZE) {
                break;
            }
            afterAppId = batch.getLast().appId();
        }
        if (!handled) {
            MonitoredTaskOutcome.skipped("No new heartbeat IP alerts or suspensions");
        }
    }

    private void notifyOwner(HeartbeatIpCount row, long window, long threshold, long duration,
                             String subject, String body) {
        var variables = Map.of(
                "appId", row.application(),
                "ipList", row.ipList(),
                "ipCount", Long.toString(row.ipCount()),
                "threshold", Long.toString(threshold),
                "lookback", Duration.ofMillis(window).toString().substring(2).toLowerCase(Locale.ROOT),
                "banDuration", Duration.ofMillis(duration).toString().substring(2).toLowerCase(Locale.ROOT),
                "suspendedAt", row.suspendedAt().toInstant().toString(),
                "unbanAt", row.unbanAt().toInstant().toString());
        try {
            if (!messages.publishSystemToUser(row.owner(), NotificationCategory.ACCOUNT_SECURITY,
                    PlainTextMailTemplate.render(subject, variables), PlainTextMailTemplate.render(body, variables), false)) {
                throw new IllegalStateException("Heartbeat suspension notice was not delivered");
            }
        } catch (BusinessException exception) {
            throw new IllegalStateException("Unable to deliver heartbeat suspension notice", exception);
        }
    }

    private boolean queueHeartbeatAlerts(List<HeartbeatIpCount> batch, long window, long threshold,
                                         OffsetDateTime end, long cooldown) {
        Module module = Module.HEARTBEAT;
        var keys = new ArrayList<String>();
        keys.add(module.stream());
        var args = new ArrayList<>(List.of(Long.toString(window), Long.toString(threshold),
                Long.toString(end.toInstant().toEpochMilli()), Integer.toString(QUEUE_LIMIT), Long.toString(cooldown)));
        for (var row : batch) {
            keys.add(module.prefix() + ":ips:" + row.appId() + ":" + cooldown + ":" + threshold + ":cooldown");
            args.add(Long.toString(row.appId()));
            args.add(Long.toString(row.ipCount()));
        }
        Long result = redis.execute(QUEUE_HEARTBEATS, keys, args.toArray());
        if (result == null || result < 0) {
            throw new IllegalStateException("Unable to queue heartbeat IP alerts");
        }
        return result > 0;
    }

    private void warn(String reason) {
        long now = System.currentTimeMillis();
        long next = nextWarning.get();
        if (now >= next && nextWarning.compareAndSet(next, now + 60_000)) {
            log.warn("Unable to queue a BTN report volume alert ({})", reason);
        }
    }

    @Scheduled(fixedDelay = DELIVERY_DELAY, initialDelay = DELIVERY_DELAY)
    @MonitoredScheduledTask(id = "btn-report-volume-alerts", group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.btn-report-volume-alerts.name",
            descriptionKey = "admin.tasks.items.btn-report-volume-alerts.description",
            scheduleType = TaskScheduleType.FIXED_DELAY, intervalMillis = DELIVERY_DELAY, initialDelayMillis = DELIVERY_DELAY)
    public void deliver() {
        boolean handled = false;
        for (Module module : Module.values()) {
            try {
                // Avoid database work while idle or when the feature has never been enabled.
                Long queued = redis.opsForStream().size(module.stream());
                if (queued == null || queued == 0) {
                    continue;
                }
                String cursor = transactions.execute(status -> deliverBatch(module));
                if (cursor != null) {
                    handled = true;
                    redis.execute(TRIM_DELIVERED, List.of(module.stream()), cursor);
                }
            } catch (RuntimeException exception) {
                MonitoredTaskOutcome.failure("Unable to deliver BTN report volume alerts");
                log.warn("BTN report volume delivery failed for {} ({})", module.section,
                        exception.getClass().getSimpleName());
            }
        }
        if (!handled) {
            MonitoredTaskOutcome.skipped("No pending BTN report volume alerts");
        }
    }

    private String deliverBatch(Module module) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))",
                Boolean.class, module.stream()))) {
            return null;
        }
        String cursor = jdbc.queryForList("SELECT stream_id FROM btn_report_volume_cursors WHERE module = ?",
                String.class, module.section).stream().findFirst().orElse("0-0");
        var records = redis.<String, String>opsForStream().range(module.stream(),
                Range.rightUnbounded(Range.Bound.exclusive(cursor)), Limit.limit().count(DELIVERY_BATCH_SIZE));
        if (records == null || records.isEmpty()) {
            return cursor;
        }
        var recipients = recipients(module);
        // Advance past queued request-count alerts from older heartbeat producers without sending them.
        var alerts = records.stream().map(record -> record.getValue())
                .filter(fields -> module != Module.HEARTBEAT || "unique_ips".equals(fields.get("metric")))
                .map(Alert::from).toList();
        if (!recipients.isEmpty() && !alerts.isEmpty()) {
            var applications = apps.listByIds(alerts.stream().map(Alert::appId).distinct().toList()).stream()
                    .filter(app -> app.getDeleteAt() == null && (module == Module.HEARTBEAT || !app.isSuspended()))
                    .collect(Collectors.toMap(Userapp::getId, app -> app));
            for (Alert alert : alerts) {
                Userapp app = applications.get(alert.appId());
                if (app != null) {
                    for (long recipient : recipients) {
                        send(module, app, alert, recipient);
                    }
                }
            }
        }
        String through = records.getLast().getId().getValue();
        jdbc.update("""
                INSERT INTO btn_report_volume_cursors (module, stream_id) VALUES (?, ?)
                ON CONFLICT (module) DO UPDATE SET stream_id = EXCLUDED.stream_id
                """, module.section, through);
        return through;
    }

    private List<Long> recipients(Module module) {
        if (!config.booleanValue(module.section, "volumeRiskEnabled")) {
            return List.of();
        }
        var configured = AnalyseModuleConfigService.recipientUids(config.text(module.section, "volumeRiskRecipientUids"));
        return configured.isEmpty() ? List.of() : users.listByIds(configured).stream()
                .filter(AdminPolicy::hasModeratorAccess).map(User::getId).toList();
    }

    private void send(Module module, Userapp app, Alert alert, long recipient) {
        boolean heartbeat = module == Module.HEARTBEAT;
        String summary = heartbeat ? """
                此 BTN 应用在查询时段内的心跳来源 IP 数超过设定阈值。每个 IP 只计一次。
                This BTN application exceeded the unique heartbeat IP threshold during the lookback period.
                """ : """
                此 BTN 应用在一个汇报窗口内的条目数超过设定阈值。请核查上报频率和数据量。
                This BTN application exceeded the configured entry count within one reporting window. Review its reporting frequency and volume.
                """;
        String countLabel = heartbeat ? "唯一 IP 数 / Unique IPs" : "窗口内条目数（至少）/ Entries within window (at least)";
        String content = summary + """

                上报模块 / Reporting module：%s
                AppId：%s
                应用主键 ID / Application record ID：%d
                用户 UID / User UID：%d
                %s：%d
                阈值 / Threshold：%d
                %s：%s
                发现时间 / Detected at：%s
                """.formatted(module.label, app.getAppId(), app.getId(), app.getOwner(), countLabel, alert.count(),
                alert.threshold(), heartbeat ? "查询时长 / Lookback" : "汇报窗口 / Reporting window",
                Duration.ofMillis(alert.window()), Instant.ofEpochMilli(alert.observedAt()));
        try {
            if (!messages.publishSystemToUser(recipient, NotificationCategory.ACCOUNT_SECURITY,
                    "BTN 应用上报量预警 / BTN reporting volume alert", content, false)) {
                throw new IllegalStateException("BTN report volume alert was not delivered");
            }
        } catch (BusinessException exception) {
            throw new IllegalStateException("Unable to deliver BTN report volume alert");
        }
    }

    public enum Module {
        HEARTBEAT("heartbeat", "心跳 / Heartbeat"),
        BAN_HISTORY("syncBanHistory", "封禁历史 / Ban History"),
        SWARM("syncSwarm", "种群数据 / Swarm");

        private final String section;
        private final String label;

        Module(String section, String label) {
            this.section = section;
            this.label = label;
        }

        private String prefix() {
            return "sparkle:{btn-report-volume:" + section + "}";
        }

        String stream() {
            return prefix() + ":alerts";
        }
    }

    private record Alert(long appId, long count, long threshold, long window, long observedAt) {
        static Alert from(Map<String, String> fields) {
            return new Alert(Long.parseLong(fields.get("application")), Long.parseLong(fields.get("count")),
                    Long.parseLong(fields.get("threshold")), Long.parseLong(fields.get("window")),
                    Long.parseLong(fields.get("observed_at")));
        }
    }
}
