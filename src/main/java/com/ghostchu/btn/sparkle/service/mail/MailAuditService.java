package com.ghostchu.btn.sparkle.service.mail;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditEntry;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditSettings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.MailAuditMapper;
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
    private final MailAuditMapper mailAuditMapper;
    private final BatchDeleteExecutor batchDeleteExecutor;

    public MailAuditService(DatabaseConfigService configService, MailAuditMapper mailAuditMapper) {
        this(configService, mailAuditMapper, BatchDeleteExecutor.withDefaults());
    }

    @Autowired
    public MailAuditService(
            DatabaseConfigService configService,
            MailAuditMapper mailAuditMapper,
            BatchDeleteExecutor batchDeleteExecutor
    ) {
        this.configService = configService;
        this.mailAuditMapper = mailAuditMapper;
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
        mailAuditMapper.insertSent(sentAt, from, recipient, subject, blindCopied);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<AuditEntry> list(long page, int size) {
        OffsetDateTime cutoff = cutoff();
        long total = mailAuditMapper.countSince(cutoff);
        long pages = Math.ceilDiv(total, size);
        long current = Math.clamp(page, 1, Math.max(1, pages));
        var records = mailAuditMapper.listSince(cutoff, size, (current - 1) * size).stream()
                .map(row -> new AuditEntry(row.id(), row.sentAt(), row.fromAddress(),
                        row.recipientAddress(), row.subject(), row.blindCopied()))
                .toList();
        return new PageResult<>(records, current, size, total, pages);
    }

    @Scheduled(fixedDelay = CLEANUP_MILLIS, initialDelay = CLEANUP_MILLIS)
    @MonitoredScheduledTask(id = "smtp-mail-audit-cleanup", group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.smtp-mail-audit-cleanup.name",
            descriptionKey = "admin.tasks.items.smtp-mail-audit-cleanup.description",
            scheduleType = TaskScheduleType.FIXED_DELAY, intervalMillis = CLEANUP_MILLIS, initialDelayMillis = CLEANUP_MILLIS)
    public void cleanup() {
        OffsetDateTime cutoff = cutoff();
        var result = batchDeleteExecutor.deleteAll("smtp-mail-audit-cleanup",
                limit -> mailAuditMapper.cleanupExpiredBatch(cutoff, limit));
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
