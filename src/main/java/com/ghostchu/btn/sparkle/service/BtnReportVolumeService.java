package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper.HeartbeatIpCount;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.mail.PlainTextMailTemplate;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@Service
public class BtnReportVolumeService implements SmartInitializingSingleton {
    private static final String TASK = "btn-report-volume-alerts";
    static final String HEARTBEAT_SCAN_MODULE = "btn-heartbeat-ip-scan";
    private static final int SCAN_BATCH_SIZE = 500;
    private static final DefaultRedisScript<String> RESERVE = new DefaultRedisScript<>("""
            local selected = {}
            for i, key in ipairs(KEYS) do
                if redis.call('SET', key, ARGV[1], 'NX', 'PX', ARGV[2]) then
                    table.insert(selected, i)
                end
            end
            return table.concat(selected, ',')
            """, String.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            for _, key in ipairs(KEYS) do
                if redis.call('GET', key) == ARGV[1] then redis.call('DEL', key) end
            end
            return 1
            """, Long.class);
    private static final DefaultRedisScript<String> COUNT_REPORT = counterScript();

    private final SparkleMqService mq;
    private final TaskStatusService tasks;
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
                                  UserAppsHeartbeatMapper heartbeats, SparkleMqService mq, TaskStatusService tasks) {
        this.config = config;
        this.redis = redis;
        this.apps = apps;
        this.users = users;
        this.messages = messages;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.heartbeats = heartbeats;
        this.mq = mq;
        this.tasks = tasks;
        tasks.ensure(new TaskDefinition(TASK, TaskGroup.MAINTENANCE, TaskKind.ASYNC,
                "admin.tasks.items.btn-report-volume-alerts.name", "admin.tasks.items.btn-report-volume-alerts.description",
                TaskScheduleType.EVENT, "", 0L, 0L, null, true));
    }

    @Override
    public void afterSingletonsInstantiated() {
        String topic = SparkleMqTopics.BTN_REPORT_VOLUME;
        mq.subscribe(mq.topic(topic), mq.consumerGroup(topic), "*", 1, 2, this::consume);
    }

    private static DefaultRedisScript<String> counterScript() {
        var script = new DefaultRedisScript<String>();
        script.setLocation(new ClassPathResource("redis/btn-report-volume.lua"));
        script.setResultType(String.class);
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
            UUID id = UUID.randomUUID();
            String cooldown = appKey + ":cooldown";
            String result = redis.execute(COUNT_REPORT, List.of(appKey + ":time", appKey + ":total", cooldown),
                    Long.toString(window), Long.toString(threshold), Integer.toString(rows), id.toString());
            if (result != null && !result.isEmpty()) {
                String[] values = result.split(":");
                var alert = new Alert(appId, Long.parseLong(values[0]), threshold, window, Long.parseLong(values[1]));
                publish(new Batch(id, module, List.of(alert)), List.of(cooldown));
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
                    // Alert delivery failures must not prevent later batches from being suspended.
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
        UUID id = UUID.randomUUID();
        var keys = batch.stream().map(row -> module.prefix() + ":ips:" + row.appId() + ":" + cooldown
                + ":" + threshold + ":cooldown").toList();
        String selected = redis.execute(RESERVE, keys, id.toString(), Long.toString(cooldown));
        if (selected == null || selected.isEmpty()) {
            return false;
        }
        var alerts = java.util.Arrays.stream(selected.split(",")).map(index -> batch.get(Integer.parseInt(index) - 1))
                .map(row -> new Alert(row.appId(), row.ipCount(), threshold, window, end.toInstant().toEpochMilli()))
                .toList();
        publish(new Batch(id, module, alerts), keys);
        return true;
    }

    private void publish(Batch batch, List<String> cooldowns) {
        String key = batch.id().toString();
        try {
            mq.sendJson(mq.topic(SparkleMqTopics.BTN_REPORT_VOLUME), null, key, batch);
        } catch (RuntimeException e) {
            // Allow the next observation to retry without clearing another producer's cooldown.
            redis.execute(RELEASE, cooldowns, key);
            throw e;
        }
    }

    private void warn(String reason) {
        long now = System.currentTimeMillis();
        long next = nextWarning.get();
        if (now >= next && nextWarning.compareAndSet(next, now + 60_000)) {
            log.warn("Unable to queue a BTN report volume alert ({})", reason);
        }
    }

    public void consume(MqMessage message) {
        var run = tasks.begin(TASK, "EVENT");
        try {
            var batch = mq.deserializeJson(message, Batch.class);
            if (Boolean.TRUE.equals(transactions.execute(status -> deliverBatch(batch)))) {
                run.success("Delivered BTN report volume alerts");
            } else {
                run.skipped("No new BTN report volume alerts");
            }
        } catch (RuntimeException e) {
            var failure = new IllegalStateException("BTN report volume delivery failed", e);
            run.failure(failure);
            throw failure;
        }
    }

    private boolean deliverBatch(Batch batch) {
        // Serialize redeliveries of this batch until the first inbox transaction commits.
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0)) IS NOT NULL",
                Boolean.class, batch.id().toString());
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM user_messages WHERE dispatch_id = ?)",
                Boolean.class, batch.id()))) {
            return false;
        }
        boolean delivered = false;
        var module = batch.module();
        var alerts = batch.alerts();
        var recipients = recipients(module);
        if (!recipients.isEmpty() && !alerts.isEmpty()) {
            var applications = apps.listByIds(alerts.stream().map(Alert::appId).distinct().toList()).stream()
                    .filter(app -> app.getDeleteAt() == null && (module == Module.HEARTBEAT || !app.isSuspended()))
                    .collect(Collectors.toMap(Userapp::getId, app -> app));
            for (Alert alert : alerts) {
                Userapp app = applications.get(alert.appId());
                if (app != null) {
                    for (long recipient : recipients) {
                        send(batch.id(), module, app, alert, recipient);
                        delivered = true;
                    }
                }
            }
        }
        return delivered;
    }

    private List<Long> recipients(Module module) {
        if (!config.booleanValue(module.section, "volumeRiskEnabled")) {
            return List.of();
        }
        var configured = AnalyseModuleConfigService.recipientUids(config.text(module.section, "volumeRiskRecipientUids"));
        return configured.isEmpty() ? List.of() : users.listByIds(configured).stream()
                .filter(AdminPolicy::hasModeratorAccess).map(User::getId).toList();
    }

    private void send(UUID dispatchId, Module module, Userapp app, Alert alert, long recipient) {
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
            if (!messages.publishSystemToUser(dispatchId, recipient, NotificationCategory.ACCOUNT_SECURITY,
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
    }

    private record Batch(UUID id, Module module, List<Alert> alerts) {}
    private record Alert(long appId, long count, long threshold, long window, long observedAt) {}
}
