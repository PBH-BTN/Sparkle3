package com.ghostchu.btn.sparkle.service.mail;

import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.MailSecurity;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.SenderIdentity;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.Smtp;
import jakarta.mail.internet.InternetAddress;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SmtpMailService {
    private final MailSettingsService settingsService;
    private final MailAuditService mailAuditService;

    public boolean available() {
        return settingsService.smtpConfigured(settingsService.get());
    }

    public String send(
            SenderIdentity senderIdentity,
            String recipient,
            String subject,
            String text,
            UUID replyToken
    ) throws MailDeliveryException {
        return send(senderIdentity, recipient, subject, text, replyToken, null);
    }

    public String send(SenderIdentity senderIdentity, String recipient, String subject, String text,
                       UUID replyToken, String unsubscribeUrl) throws MailDeliveryException {
        return deliver(senderIdentity, recipient, subject, text, replyToken, unsubscribeUrl, false);
    }

    public void sendVerification(String email, String code) throws MailDeliveryException {
        deliver(null, email, "Sparkle · 邮箱验证 / Verify your email",
                "验证码 / Verification code: " + code + "\n10 分钟内有效。Valid for 10 minutes.", null, null, true);
    }

    private String deliver(SenderIdentity senderIdentity, String recipient, String subject, String text,
                           UUID replyToken, String unsubscribeUrl, boolean confidential) throws MailDeliveryException {
        MailRuntimeSettings settings = settingsService.get();
        if (!settingsService.smtpConfigured(settings)) {
            throw new MailDeliveryException("SMTP is disabled or not fully configured");
        }
        String fromAddress = senderIdentity == null
                || senderIdentity.address() == null
                || senderIdentity.address().isBlank()
                ? settingsService.systemSenderAddress(settings)
                : senderIdentity.address();
        String fromName = senderIdentity == null
                || senderIdentity.name() == null
                || senderIdentity.name().isBlank()
                ? settingsService.systemSenderName(settings)
                : senderIdentity.name();
        if (!MailSettingsService.validAddress(fromAddress)) {
            throw new MailDeliveryException("SMTP sender address is invalid");
        }
        InternetAddress recipientAddress = parseSingleRecipient(recipient);
        JavaMailSenderImpl mailSender = createSender(settings.smtp());
        try {
            var auditSettings = mailAuditService.settings();
            var mimeMessage = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(
                    mimeMessage,
                    unsubscribeUrl != null,
                    StandardCharsets.UTF_8.name()
            );
            var senderAddress = new InternetAddress(
                    fromAddress,
                    safeHeader(fromName),
                    StandardCharsets.UTF_8.name()
            );
            helper.setFrom(senderAddress);
            helper.setTo(recipientAddress);
            boolean blindCopied = false;
            if (!confidential && !auditSettings.bccAddress().isBlank()) {
                MailAuditService.validateBccAddress(auditSettings.bccAddress());
                var bcc = new InternetAddress(auditSettings.bccAddress(), true);
                if (!bcc.equals(recipientAddress)) {
                    helper.setBcc(bcc);
                    blindCopied = true;
                }
            }
            String mailSubject = safeHeader(subject);
            helper.setSubject(mailSubject);
            String body = text == null ? "" : text;
            if (unsubscribeUrl == null) {
                helper.setText(body, false);
            } else {
                String prompt = "未来不想继续接收此类邮件？点击 ";
                helper.setText(body + "\n\n" + prompt + "退订(Unsubscribe)：" + unsubscribeUrl,
                        "<div style=\"white-space:pre-wrap\">" + org.springframework.web.util.HtmlUtils.htmlEscape(body)
                                + "</div><p>" + prompt + "<a href=\""
                                + org.springframework.web.util.HtmlUtils.htmlEscape(unsubscribeUrl)
                                + "\">退订(Unsubscribe)</a>。</p>");
            }
            mimeMessage.setHeader("X-Mailer", "Sparkle BTN");

            String messageId = null;
            if (replyToken != null && settingsService.replyByEmailAvailable(settings)) {
                String replyAddress = settingsService.replyAddress(settings);
                if (!MailSettingsService.validAddress(replyAddress)) {
                    throw new MailDeliveryException("POP3 reply address is invalid");
                }
                helper.setReplyTo(new InternetAddress(replyAddress));
                messageId = messageId(replyToken, fromAddress);
                mimeMessage.setHeader("Message-ID", messageId);
                mimeMessage.setHeader("X-Sparkle-Reply-Token", replyToken.toString());
            }
            mailSender.send(mimeMessage);
            if (Boolean.TRUE.equals(auditSettings.enabled())) {
                try {
                    mailAuditService.recordSent(OffsetDateTime.now(ZoneOffset.UTC), senderAddress.getAddress(),
                            recipientAddress.getAddress(), mailSubject, blindCopied);
                } catch (RuntimeException exception) {
                    // The SMTP server already accepted the message. Avoid a duplicate on retry.
                    log.error("Unable to record an accepted SMTP delivery: {}", exception.getClass().getSimpleName());
                }
            }
            return messageId;
        } catch (MailDeliveryException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new MailDeliveryException(
                    "SMTP delivery failed: " + exception.getClass().getSimpleName(),
                    exception
            );
        }
    }

    private JavaMailSenderImpl createSender(Smtp smtp) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(smtp.host());
        sender.setPort(smtp.port());
        sender.setUsername(emptyToNull(smtp.username()));
        sender.setPassword(emptyToNull(smtp.password()));
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        boolean ssl = smtp.security() == MailSecurity.SSL;
        sender.setProtocol(ssl ? "smtps" : "smtp");

        Properties properties = new Properties();
        String prefix = ssl ? "mail.smtps." : "mail.smtp.";
        properties.setProperty(prefix + "auth", String.valueOf(smtp.auth()));
        properties.setProperty(prefix + "connectiontimeout",
                String.valueOf(smtp.connectionTimeoutSeconds() * 1_000L));
        properties.setProperty(prefix + "timeout",
                String.valueOf(smtp.readTimeoutSeconds() * 1_000L));
        properties.setProperty(prefix + "writetimeout",
                String.valueOf(smtp.writeTimeoutSeconds() * 1_000L));
        if (ssl) {
            properties.setProperty("mail.smtps.ssl.enable", "true");
            properties.setProperty("mail.smtps.ssl.checkserveridentity", "true");
        } else if (smtp.security() == MailSecurity.STARTTLS) {
            properties.setProperty("mail.smtp.starttls.enable", "true");
            properties.setProperty("mail.smtp.starttls.required", "true");
        }
        sender.setJavaMailProperties(properties);
        return sender;
    }

    private InternetAddress parseSingleRecipient(String recipient) throws MailDeliveryException {
        try {
            InternetAddress[] addresses = InternetAddress.parse(recipient, true);
            if (addresses.length != 1 || addresses[0].isGroup()) {
                throw new MailDeliveryException("Exactly one email recipient is required");
            }
            addresses[0].validate();
            return addresses[0];
        } catch (MailDeliveryException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new MailDeliveryException("Email recipient is invalid", exception);
        }
    }

    private String messageId(UUID replyToken, String fromAddress) {
        String domain = "sparkle.invalid";
        int separator = fromAddress == null ? -1 : fromAddress.lastIndexOf('@');
        if (separator >= 0 && separator + 1 < fromAddress.length()) {
            String candidate = fromAddress.substring(separator + 1)
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9.-]", "");
            if (!candidate.isBlank()) {
                domain = candidate;
            }
        }
        return "<sparkle." + replyToken + "@" + domain + ">";
    }

    public static UUID replyTokenFromMessageId(String messageId) {
        if (messageId == null || messageId.isBlank()) {
            return null;
        }
        var matcher = java.util.regex.Pattern.compile(
                "(?i)<sparkle\\.([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})@"
        ).matcher(messageId);
        if (!matcher.find()) {
            return null;
        }
        try {
            return UUID.fromString(matcher.group(1));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String safeHeader(String value) {
        return value == null ? "" : value.replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
    }

    private String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
