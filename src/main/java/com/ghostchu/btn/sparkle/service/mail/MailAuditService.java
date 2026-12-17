package com.ghostchu.btn.sparkle.service.mail;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditEntry;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditSettings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.DatabaseConfigService;
import com.ghostchu.btn.sparkle.service.retention.BatchDeleteExecutor;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;

@Service
public class MailAuditService {
    public static final String ENABLED_KEY = "sparkle.mail.audit.enabled";
    public static final String BCC_ADDRESS_KEY = "sparkle.mail.smtp.audit-bcc-address";
    private static final int RETENTION_DAYS = 30;
    private static final long CLEANUP_MILLIS = 3_600_000;

    private final DatabaseConfigService configService;
    private final JdbcTemplate jdbc;
    private final BatchDeleteExecutor batchDeleteExecutor;

    public MailAuditService(DatabaseConfigService configService, JdbcTemplate jdbc) {
        this(configService, jdbc, BatchDeleteExecutor.withDefaults());
    }

    @Autowired
    public MailAuditService(
            DatabaseConfigService configService,
            JdbcTemplate jdbc,
            BatchDeleteExecutor batchDeleteExecutor
    ) {
        this.configService = configService;
        this.jdbc = jdbc;
        this.batchDeleteExecutor = batchDeleteExecutor;
    }

    public AuditSettings settings() {
        var values = configService.getRawValues(List.of(ENABLED_KEY, BCC_ADDRESS_KEY));
        return effectiveSettings(values.getOrDefault(ENABLED_KEY, "false"), values.getOrDefault(BCC_ADDRESS_KEY, ""));
    }

    @Transactional(rollbackFor = BusinessException.class)
    public AuditSettings update(AuditSettings request, Long operatorId) throws BusinessException {
        if (request.enabled() == null || request.bccAddress() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Both mail audit settings are required");
        }
        String address = request.bccAddress().strip();
        validateBccAddress(address);
        configService.update(ENABLED_KEY, request.enabled().toString(), operatorId);
        configService.update(BCC_ADDRESS_KEY, address, operatorId);
        return effectiveSettings(request.enabled().toString(), address);
    }

    private AuditSettings effectiveSettings(String enabled, String address) {
        String effectiveEnabled = Objects.requireNonNullElse(configService.getExternalOverride(ENABLED_KEY, enabled), enabled);
        String effectiveAddress = Objects.requireNonNullElse(configService.getExternalOverride(BCC_ADDRESS_KEY, address), address);
        return new AuditSettings(Boolean.parseBoolean(effectiveEnabled.strip()), effectiveAddress.strip());
    }

    public static void validateBccAddress(String address) throws BusinessException {
        if (address.isBlank()) {
            return;
        }
        try {
            var mailbox = new InternetAddress(address, true);
            if (address.length() <= 320 && address.equals(mailbox.getAddress()) && !mailbox.isGroup()
                    && address.codePoints().noneMatch(Character::isISOControl)) {
                return;
            }
        } catch (AddressException ignored) {
            // Report the same validation error for every malformed address.
        }
        throw new BusinessException(HttpStatus.BAD_REQUEST, "Enter a single valid blind-copy email address");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSent(OffsetDateTime sentAt, String from, String recipient, String subject, boolean blindCopied) {
        jdbc.update("""
                INSERT INTO smtp_mail_audit (sent_at, from_address, recipient_address, subject, blind_copied)
                VALUES (?, ?, ?, ?, ?)
                """, sentAt, from, recipient, subject, blindCopied);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<AuditEntry> list(long page, int size) {
        OffsetDateTime cutoff = cutoff();
        long total = jdbc.queryForObject("SELECT count(*) FROM smtp_mail_audit WHERE sent_at >= ?", Long.class, cutoff);
        long pages = Math.ceilDiv(total, size);
        long current = Math.clamp(page, 1, Math.max(1, pages));
        var records = jdbc.query("""
                SELECT id, sent_at, from_address, recipient_address, subject, blind_copied
                FROM smtp_mail_audit WHERE sent_at >= ?
                ORDER BY sent_at DESC, id DESC LIMIT ? OFFSET ?
                """, (rs, row) -> new AuditEntry(rs.getString("id"), rs.getObject("sent_at", OffsetDateTime.class),
                rs.getString("from_address"), rs.getString("recipient_address"), rs.getString("subject"),
                rs.getBoolean("blind_copied")), cutoff, size, (current - 1) * size);
        return new PageResult<>(records, current, size, total, pages);
    }

    @Scheduled(fixedDelay = CLEANUP_MILLIS, initialDelay = CLEANUP_MILLIS)
    @MonitoredScheduledTask(id = "smtp-mail-audit-cleanup", group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.smtp-mail-audit-cleanup.name",
            descriptionKey = "admin.tasks.items.smtp-mail-audit-cleanup.description",
            scheduleType = TaskScheduleType.FIXED_DELAY, intervalMillis = CLEANUP_MILLIS, initialDelayMillis = CLEANUP_MILLIS)
    public void cleanup() {
        OffsetDateTime cutoff = cutoff();
        var result = batchDeleteExecutor.deleteAll("smtp-mail-audit-cleanup", limit -> jdbc.update("""
                WITH expired AS (
                    SELECT id FROM smtp_mail_audit WHERE sent_at < ?
                    ORDER BY sent_at, id LIMIT ? FOR UPDATE SKIP LOCKED
                )
                DELETE FROM smtp_mail_audit audit USING expired WHERE audit.id = expired.id
                """, cutoff, limit));
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("SMTP audit cleanup is already running");
        } else if (result.totalDeleted() == 0) {
            MonitoredTaskOutcome.skipped("No expired SMTP audit records");
        }
    }

    private OffsetDateTime cutoff() {
        return OffsetDateTime.now(ZoneOffset.UTC).minusDays(RETENTION_DAYS);
    }
}
