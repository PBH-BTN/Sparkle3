package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import com.ghostchu.btn.sparkle.controller.admin.dto.VersionAlertModels.VersionAlertRule;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.service.mail.MailSettingsService;
import com.ghostchu.btn.sparkle.service.mail.SmtpMailService;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VersionAlertServiceTest {
    private static final String RULES_KEY = "sparkle:admin:version-alerts:rules";
    private static final String INITIALIZED_KEY = "sparkle:admin:version-alerts:initialized";
    private static final String SENT_KEY_PREFIX = "sparkle:admin:version-alerts:sent:";
    private static final String IN_FLIGHT_KEY_PREFIX = "sparkle:admin:version-alerts:inflight:";
    private static final String LEGACY_RULE_ID = "legacy-pbh-9.3.0-security";
    private static final String LEGACY_SENT_KEY_PREFIX = "pbh-930-security-alert:";

    private RedisTemplate<String, String> redisTemplate;
    private HashOperations<String, Object, Object> hashOps;
    private ValueOperations<String, String> valueOps;
    private ObjectMapper objectMapper;
    private IUserService userService;
    private TaskStatusService taskStatusService;
    private TaskStatusService.TaskExecution taskExecution;
    private UserMessageService messageService;
    private NotificationPreferenceService notificationPreferenceService;
    private SparkleMqService mqService;
    private VersionAlertService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        hashOps = mock(HashOperations.class);
        valueOps = mock(ValueOperations.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        userService = mock(IUserService.class);
        taskStatusService = mock(TaskStatusService.class);
        taskExecution = mock(TaskStatusService.TaskExecution.class);
        messageService = mock(UserMessageService.class);
        notificationPreferenceService = mock(NotificationPreferenceService.class);
        mqService = mock(SparkleMqService.class);

        when(redisTemplate.opsForHash()).thenReturn(hashOps);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.hasKey(INITIALIZED_KEY)).thenReturn(true);
        when(taskStatusService.begin(eq("version-alert-delivery"), eq("EVENT"))).thenReturn(taskExecution);
        when(mqService.isRocketMqEnabled()).thenReturn(true);
        when(mqService.topic(SparkleMqTopics.BTN_VERSION_ALERT)).thenReturn("sparkle3_btn_version_alert");

        service = new VersionAlertService(
                redisTemplate,
                objectMapper,
                mock(SmtpMailService.class),
                mock(MailSettingsService.class),
                userService,
                taskStatusService,
                messageService,
                notificationPreferenceService,
                mock(MailUnsubscribeService.class)
        );
        ReflectionTestUtils.setField(service, "mqService", mqService);
    }

    @Test
    void evaluateAsyncSkipsMqPublishWhenAlreadySentInRedis() throws Exception {
        VersionAlertRule rule = sampleRule("rule-1", "PeerBanHelper", "<=9.3.0", true);
        stubRules(rule);
        String sentKey = SENT_KEY_PREFIX + "rule-1:42";
        when(redisTemplate.hasKey(sentKey)).thenReturn(true);

        service.evaluateAsync(42L, "PeerBanHelper/9.3.0");
        service.evaluateAsync(42L, "PeerBanHelper/9.3.0");

        verify(mqService, never()).sendJsonAsync(anyString(), anyString(), anyString(), any());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        verify(redisTemplate, times(2)).hasKey(sentKey);
    }

    @Test
    void evaluateAsyncPublishesOnceAndSuppressesConcurrentBurstViaRedisInFlightKey() throws Exception {
        VersionAlertRule rule = sampleRule("rule-1", "PeerBanHelper", "<=9.3.0", true);
        stubRules(rule);
        String sentKey = SENT_KEY_PREFIX + "rule-1:7";
        String inFlightKey = IN_FLIGHT_KEY_PREFIX + "rule-1:7";
        when(redisTemplate.hasKey(sentKey)).thenReturn(false);
        when(valueOps.setIfAbsent(eq(inFlightKey), anyString(), eq(Duration.ofSeconds(30))))
                .thenReturn(true, false, false);

        service.evaluateAsync(7L, "PeerBanHelper/9.2.1");
        service.evaluateAsync(7L, "PeerBanHelper/9.2.1");
        service.evaluateAsync(7L, "PeerBanHelper/9.2.1");

        verify(mqService, times(1)).sendJsonAsync(
                eq("sparkle3_btn_version_alert"),
                eq("VERSION_ALERT"),
                eq("7"),
                any(VersionAlertService.VersionAlertMqPayload.class)
        );
        verify(valueOps, times(3)).setIfAbsent(eq(inFlightKey), anyString(), eq(Duration.ofSeconds(30)));
    }

    @Test
    void evaluateAsyncBackfillsLegacySentKeyAndSkipsMqPublish() throws Exception {
        VersionAlertRule rule = sampleRule(LEGACY_RULE_ID, "PeerBanHelper", "9.3.0", true);
        stubRules(rule);
        String sentKey = SENT_KEY_PREFIX + LEGACY_RULE_ID + ":99";
        String legacyKey = LEGACY_SENT_KEY_PREFIX + "99";
        when(redisTemplate.hasKey(sentKey)).thenReturn(false);
        when(redisTemplate.hasKey(legacyKey)).thenReturn(true);

        service.evaluateAsync(99L, "PeerBanHelper/9.3.0");

        verify(valueOps, times(1)).set(eq(sentKey), anyString());
        verify(mqService, never()).sendJsonAsync(anyString(), anyString(), anyString(), any());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void evaluateAsyncFallsThroughWhenRedisPreCheckFails() throws Exception {
        VersionAlertRule rule = sampleRule("rule-1", "PeerBanHelper", "<=9.3.0", true);
        stubRules(rule);
        String sentKey = SENT_KEY_PREFIX + "rule-1:15";
        String inFlightKey = IN_FLIGHT_KEY_PREFIX + "rule-1:15";
        when(redisTemplate.hasKey(sentKey)).thenThrow(new RuntimeException("redis timeout"));
        when(valueOps.setIfAbsent(eq(inFlightKey), anyString(), eq(Duration.ofSeconds(30))))
                .thenThrow(new RuntimeException("redis timeout"));

        service.evaluateAsync(15L, "PeerBanHelper/9.3.0");

        verify(mqService, times(1)).sendJsonAsync(
                eq("sparkle3_btn_version_alert"),
                eq("VERSION_ALERT"),
                eq("15"),
                any(VersionAlertService.VersionAlertMqPayload.class)
        );
    }

    @Test
    void deliverVersionAlertSkipsDatabaseLookupWhenAlreadySentInRedis() {
        VersionAlertRule rule = sampleRule("rule-1", "PeerBanHelper", "<=9.3.0", true);
        String sentKey = SENT_KEY_PREFIX + "rule-1:55";
        when(redisTemplate.hasKey(sentKey)).thenReturn(true);

        service.deliverVersionAlert(
                55L,
                "PeerBanHelper/9.3.0",
                List.of(new VersionAlertService.RuleMatch(rule, "9.3.0")),
                true
        );

        verify(userService, never()).getById(anyLong());
        verify(taskExecution).skipped("Version alert already delivered");
    }

    @Test
    void deliverVersionAlertDeliversWhenUnsentInRedis() throws Exception {
        VersionAlertRule rule = sampleRule("rule-1", "PeerBanHelper", "<=9.3.0", true);
        String sentKey = SENT_KEY_PREFIX + "rule-1:88";
        when(redisTemplate.hasKey(sentKey)).thenReturn(false);
        when(valueOps.setIfAbsent(eq(sentKey), anyString())).thenReturn(true);
        when(messageService.publishSystemToUser(
                eq(88L),
                eq(NotificationCategory.CLIENT_SECURITY),
                anyString(),
                anyString(),
                eq(false)
        )).thenReturn(true);
        when(notificationPreferenceService.emailEnabled(88L, NotificationCategory.CLIENT_SECURITY)).thenReturn(false);

        User user = new User()
                .setId(88L)
                .setNickname("tester")
                .setEmail("tester@example.com");
        when(userService.getById(88L)).thenReturn(user);

        service.deliverVersionAlert(
                88L,
                "PeerBanHelper/9.3.0",
                List.of(new VersionAlertService.RuleMatch(rule, "9.3.0")),
                true
        );

        verify(userService, times(1)).getById(88L);
        verify(messageService, times(1)).publishSystemToUser(
                eq(88L),
                eq(NotificationCategory.CLIENT_SECURITY),
                anyString(),
                anyString(),
                anyBoolean()
        );
    }

    private void stubRules(VersionAlertRule... rules) throws Exception {
        Map<Object, Object> entries = new java.util.LinkedHashMap<>();
        for (VersionAlertRule rule : rules) {
            entries.put(rule.id(), objectMapper.writeValueAsString(rule));
        }
        when(hashOps.entries(RULES_KEY)).thenReturn(entries);
    }

    private VersionAlertRule sampleRule(String id, String product, String requirement, boolean oncePerUser) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return new VersionAlertRule(
                id,
                "Test rule",
                true,
                product,
                requirement,
                "SECURITY",
                "Alert for {{version}}",
                "Body for {{nickname}}",
                oncePerUser,
                now,
                now,
                null
        );
    }
}
