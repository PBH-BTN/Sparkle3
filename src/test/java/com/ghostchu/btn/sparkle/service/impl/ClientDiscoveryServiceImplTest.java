package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.mapper.ClientDiscoveryMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.CareerIngestionService;
import com.ghostchu.btn.sparkle.service.ClientFeatureService;
import com.ghostchu.btn.sparkle.util.PeerIdParser;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClientDiscoveryServiceImplTest {
    @Test
    void acceptsMissingPeerClientName() {
        assertFalse(ClientDiscoveryServiceImpl.shouldSkipPeer("-qB4650-", null));
    }

    @Test
    void acceptsMissingPeerId() {
        assertFalse(ClientDiscoveryServiceImpl.shouldSkipPeer(null, "Gopeed dev"));
    }

    @Test
    void appliesPeerFilteringWhenBothValuesExist() {
        assertTrue(ClientDiscoveryServiceImpl.shouldSkipPeer(
                "-XL0012-abcdefghijkl",
                "-XL0012-client"
        ));
        assertTrue(ClientDiscoveryServiceImpl.shouldSkipPeer(
                "-qB4650-abcdefghijkl",
                "Gopeed dev"
        ));
        assertTrue(ClientDiscoveryServiceImpl.shouldSkipPeer(
                "FD6-abcdefghijklmnop",
                "Unknown"
        ));
        assertFalse(ClientDiscoveryServiceImpl.shouldSkipPeer(
                "-GP0001-abcdefghijkl",
                "Gopeed dev"
        ));
    }

    @Test
    void skipsDatabaseTransactionWhenAllHashesAreKnownInBloomFilter() {
        ClientDiscoveryServiceImpl service = new ClientDiscoveryServiceImpl();
        ClientDiscoveryMapper mapper = mock(ClientDiscoveryMapper.class);
        AdminConfigService adminConfigService = mock(AdminConfigService.class);
        RuntimeConfigView config = mock(RuntimeConfigView.class);
        when(config.clientDiscoveryEnabled()).thenReturn(true);
        when(adminConfigService.get()).thenReturn(config);

        ClientFeatureService features = mock(ClientFeatureService.class);
        PeerIdParser parser = mock(PeerIdParser.class);
        when(features.parser()).thenReturn(parser);
        when(parser.parse(anyString())).thenReturn(null);
        when(parser.classify(any(), any(), any())).thenReturn("qBittorrent");

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        CareerIngestionService career = mock(CareerIngestionService.class);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        // k = 5 bits all true -> Bloom filter hit
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.TRUE, Boolean.TRUE, Boolean.TRUE, Boolean.TRUE, Boolean.TRUE));

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "adminConfigService", adminConfigService);
        ReflectionTestUtils.setField(service, "features", features);
        ReflectionTestUtils.setField(service, "transactionManager", txManager);
        ReflectionTestUtils.setField(service, "careerIngestionService", career);
        ReflectionTestUtils.setField(service, "stringStringRedisTemplate", redis);

        service.handleClientDiscovery(1L, List.of(Pair.of("-qB4650-123456789012", "qBittorrent/4.6.5")));

        verifyNoInteractions(mapper, txManager, career);
    }

    @Test
    void deleteUnknownEvictsKnownHashesBloomFilter() {
        ClientDiscoveryServiceImpl service = new ClientDiscoveryServiceImpl();
        ClientDiscoveryMapper mapper = mock(ClientDiscoveryMapper.class);
        when(mapper.deleteUnknown()).thenReturn(3);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);

        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "stringStringRedisTemplate", redis);

        service.deleteUnknown(1L);

        verify(redis).delete(RedisKeyConstant.CLIENT_DISCOVERY_KNOWN_HASHES.getKey());
    }
}
