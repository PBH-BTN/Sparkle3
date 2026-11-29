package com.ghostchu.btn.sparkle.service.mail;

import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditSettings;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.MailSecurity;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.SenderIdentity;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.Smtp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SmtpMailServiceTest {
    private static final SenderIdentity SENDER = new SenderIdentity("sender@example.test", "Sparkle BTN");
    private static final String RECIPIENT = "recipient@example.test";
    private static final String AUDITOR = "auditor@example.test";
    private final MailSettingsService settings = mock(MailSettingsService.class);
    private final MailAuditService audit = mock(MailAuditService.class);
    private final SmtpMailService service = new SmtpMailService(settings, audit);

    @ParameterizedTest
    @CsvSource({
            "true, auditor@example.test, true",
            "true, '', false",
            "false, auditor@example.test, true",
            "false, '', false",
            "true, recipient@EXAMPLE.TEST, false"
    })
    void recordsAcceptedDeliveriesAndAddsAnIndependentEnvelopeRecipient(boolean enabled, String bcc, boolean copied)
            throws Exception {
        try (var smtp = new LocalSmtp(250)) {
            configure(smtp, enabled, bcc);
            service.send(SENDER, RECIPIENT, "Hello\r\nSparkle", "Mail content", null);

            var delivery = smtp.delivery();
            assertEquals(copied ? List.of(RECIPIENT, AUDITOR) : List.of(RECIPIENT), delivery.recipients());
            assertTrue(delivery.data().contains("To: " + RECIPIENT));
            assertTrue(delivery.data().contains("Mail content"));
            assertFalse(delivery.data().contains(AUDITOR));
            assertFalse(delivery.data().toLowerCase(Locale.ROOT).contains("\nbcc:"));
            if (enabled) {
                verify(audit).recordSent(any(), eq(SENDER.address()), eq(RECIPIENT), eq("Hello Sparkle"), eq(copied));
            }
            verify(audit).settings();
            verifyNoMoreInteractions(audit);
        }
    }

    @Test
    void doesNotRecordARejectedDelivery() throws Exception {
        try (var smtp = new LocalSmtp(554)) {
            configure(smtp, true, AUDITOR);
            assertThrows(MailDeliveryException.class, () -> service.send(SENDER, RECIPIENT, "Subject", "Body", null));
            smtp.delivery();
            verify(audit).settings();
            verifyNoMoreInteractions(audit);
        }
    }

    @Test
    void storageFailureDoesNotReportAnAcceptedDeliveryAsFailed() throws Exception {
        try (var smtp = new LocalSmtp(250)) {
            configure(smtp, true, AUDITOR);
            doThrow(new DataAccessResourceFailureException("Test audit failure"))
                    .when(audit).recordSent(any(), anyString(), anyString(), anyString(), anyBoolean());
            service.send(SENDER, RECIPIENT, "Subject", "Body", null);
            assertEquals(List.of(RECIPIENT, AUDITOR), smtp.delivery().recipients());
            verify(audit).recordSent(any(), eq(SENDER.address()), eq(RECIPIENT), eq("Subject"), eq(true));
        }
    }

    private void configure(LocalSmtp smtp, boolean enabled, String bcc) {
        var runtime = new MailRuntimeSettings(
                new Smtp(true, "127.0.0.1", smtp.port(), "", "", MailSecurity.NONE, false,
                        3, 3, 3, SENDER.address(), SENDER.name()),
                null, SENDER, SENDER);
        when(settings.get()).thenReturn(runtime);
        when(settings.smtpConfigured(runtime)).thenReturn(true);
        when(audit.settings()).thenReturn(new AuditSettings(enabled, bcc));
    }

    private record Delivery(List<String> recipients, String data) {}

    private static final class LocalSmtp implements AutoCloseable {
        private final ServerSocket server;
        private final FutureTask<Delivery> result;

        LocalSmtp(int dataStatus) throws Exception {
            server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            server.setSoTimeout(5_000);
            result = new FutureTask<>(() -> receive(dataStatus));
            Thread.ofVirtual().start(result);
        }

        int port() {
            return server.getLocalPort();
        }

        Delivery delivery() throws Exception {
            return result.get(5, TimeUnit.SECONDS);
        }

        private Delivery receive(int dataStatus) throws Exception {
            try (var socket = server.accept()) {
                socket.setSoTimeout(5_000);
                var input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                var output = socket.getOutputStream();
                List<String> recipients = new ArrayList<>();
                StringBuilder data = new StringBuilder();
                reply(output, "220 localhost");
                for (String line; (line = input.readLine()) != null; ) {
                    if (line.equals("QUIT")) {
                        reply(output, "221 Closing connection");
                        break;
                    }
                    if (line.equals("DATA")) {
                        reply(output, "354 Enter message");
                        for (String dataLine; (dataLine = input.readLine()) != null && !dataLine.equals("."); ) {
                            data.append(dataLine).append('\n');
                        }
                        reply(output, dataStatus + (dataStatus == 250 ? " Accepted" : " Message rejected"));
                    } else {
                        if (line.startsWith("RCPT TO:<")) {
                            recipients.add(line.substring("RCPT TO:<".length(), line.indexOf('>')));
                        }
                        reply(output, "250 OK");
                    }
                }
                return new Delivery(recipients, data.toString());
            }
        }

        private void reply(OutputStream output, String text) throws Exception {
            output.write((text + "\r\n").getBytes(StandardCharsets.US_ASCII));
            output.flush();
        }

        @Override
        public void close() throws Exception {
            server.close();
            result.cancel(true);
        }
    }
}
