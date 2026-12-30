package com.ghostchu.btn.sparkle.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.mapper.UserappMapper;
import com.ghostchu.btn.sparkle.service.VersionAlertService;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserappServiceImplTest {
    private UserappServiceImpl service;
    private UserappMapper mapper;
    private BtnRuntimeConfigService btnConfig;
    private RedisTemplate<String, String> redis;
    private ValueOperations<String, String> valueOps;
    private SetOperations<String, String> setOps;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        service = new UserappServiceImpl();
        mapper = mock(UserappMapper.class);
        redis = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        setOps = mock(SetOperations.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

        btnConfig = mock(BtnRuntimeConfigService.class);
        UserAccountDeletionService deletionService = mock(UserAccountDeletionService.class);
        when(deletionService.recordApplicationActivity(anyLong(), anyLong()))
                .thenReturn(UserAccountDeletionService.ApplicationActivityDecision.ALLOW);
        VersionAlertService versionAlertService = mock(VersionAlertService.class);

        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.opsForSet()).thenReturn(setOps);

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "btnConfigService", btnConfig);
        ReflectionTestUtils.setField(service, "accountDeletionService", deletionService);
        ReflectionTestUtils.setField(service, "versionAlertService", versionAlertService);
        ReflectionTestUtils.setField(service, "stringStringRedisTemplate", redis);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
    }

    @Test
    void returnsCachedUserappFromRedisWithoutDbSelectAndBatchesLastSeenFlush() throws Exception {
        Userapp stored = new Userapp()
                .setId(42L)
                .setOwner(7L)
                .setAppId("app-1")
                .setAppSecret("secret-1")
                .setCreateIp(InetAddress.ofLiteral("192.0.2.1"))
                .setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC))
                .setBtnBypass(false);
        String json = objectMapper.writeValueAsString(UserappServiceImpl.CachedUserapp.fromEntity(stored));
        when(valueOps.get(anyString())).thenReturn(json);

        Userapp result = service.loginViaCredential(
                "app-1", "secret-1", null, InetAddress.ofLiteral("192.0.2.2"), "PBH/1.0"
        );

        assertNotNull(result);
        assertEquals(42L, result.getId());
        assertEquals(7L, result.getOwner());
        verify(mapper, never()).selectOne(any());
        verify(mapper, never()).updateUserAppLastThing(anyLong(), any());
        verify(btnConfig, never()).booleanValue("userappAutoAccount", "allowRegister");
        verify(btnConfig, never()).booleanValue("userappAutoAccount", "allowLogin");
        verify(btnConfig, never()).longValue("userappAutoAccount", "holderUid");

        service.flushPendingLastSeen();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserappMapper.LastSeenUpdate>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).batchUpdateUserAppLastSeen(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals(42L, captor.getValue().getFirst().id());
        assertEquals("PBH/1.0", captor.getValue().getFirst().lastUserAgent());
    }

    @Test
    void negativeCachePreventsRepeatedDbMisses() {
        when(valueOps.get(anyString())).thenReturn("__NULL__");

        Userapp result = service.loginViaCredential(
                "bad-id", "bad-secret", null, InetAddress.ofLiteral("192.0.2.2"), "PBH/1.0"
        );

        assertNull(result);
        verify(mapper, never()).selectOne(any());
    }

    @Test
    void flushSortsLastSeenUpdatesByIdAscendingToPreventDeadlocks() {
        Userapp app20 = new Userapp().setId(20L).setOwner(2L).setAppId("a20").setAppSecret("s20");
        Userapp app5 = new Userapp().setId(5L).setOwner(1L).setAppId("a5").setAppSecret("s5");
        when(valueOps.get(anyString())).thenReturn(null);
        when(mapper.selectOne(any())).thenReturn(app20, app5);

        service.loginViaCredential("a20", "s20", null, InetAddress.ofLiteral("192.0.2.1"), "UA-20");
        service.loginViaCredential("a5", "s5", null, InetAddress.ofLiteral("192.0.2.1"), "UA-5");
        verify(redis, org.mockito.Mockito.times(2)).executePipelined(any(RedisCallback.class));

        service.flushPendingLastSeen();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserappMapper.LastSeenUpdate>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).batchUpdateUserAppLastSeen(captor.capture());
        assertEquals(List.of(5L, 20L), captor.getValue().stream().map(UserappMapper.LastSeenUpdate::id).toList());
    }

    @Test
    void evictAuthCacheDeletesTrackedCredentialKeysAndIndex() {
        when(setOps.members("sparkle:userapp:auth:id-keys:v1:42"))
                .thenReturn(Set.of("sparkle:userapp:auth:cred:v1:abc"));

        service.evictAuthCacheById(42L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(redis).delete(captor.capture());
        assertTrue(captor.getValue().contains("sparkle:userapp:auth:id-keys:v1:42"));
        assertTrue(captor.getValue().contains("sparkle:userapp:auth:cred:v1:abc"));
    }
}
