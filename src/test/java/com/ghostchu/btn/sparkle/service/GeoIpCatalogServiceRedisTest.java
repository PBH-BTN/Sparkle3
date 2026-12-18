package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeoIpCatalogServiceRedisTest {
    @SuppressWarnings("unchecked")
    private static RedisTemplate<String, String> fakeRedis(
            Map<String, String> values,
            Map<String, Map<String, String>> hashes,
            Map<String, List<String>> lists
    ) {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
        ListOperations<String, String> listOps = mock(ListOperations.class);

        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.opsForHash()).thenReturn(hashOps);
        when(redis.opsForList()).thenReturn(listOps);

        when(valueOps.get(anyString())).thenAnswer(inv -> values.get(inv.getArgument(0)));
        doAnswer(inv -> {
            values.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        doAnswer(inv -> {
            String key = inv.getArgument(0);
            Map<Object, Object> entries = inv.getArgument(1);
            Map<String, String> target = hashes.computeIfAbsent(key, ignored -> new HashMap<>());
            entries.forEach((k, v) -> target.put(String.valueOf(k), String.valueOf(v)));
            return null;
        }).when(hashOps).putAll(anyString(), anyMap());

        when(hashOps.get(anyString(), any())).thenAnswer(inv -> {
            Map<String, String> map = hashes.get(inv.<String>getArgument(0));
            return map == null ? null : map.get(String.valueOf(inv.<Object>getArgument(1)));
        });

        when(listOps.rightPushAll(anyString(), any(java.util.Collection.class))).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            java.util.Collection<String> batch = inv.getArgument(1);
            List<String> list = lists.computeIfAbsent(key, ignored -> new ArrayList<>());
            list.addAll(batch);
            return (long) list.size();
        });

        when(listOps.range(anyString(), anyLong(), anyLong())).thenAnswer(inv -> {
            List<String> list = lists.get(inv.getArgument(0));
            if (list == null || list.isEmpty()) return List.of();
            long start = inv.getArgument(1);
            long end = inv.getArgument(2);
            if (start >= list.size()) return List.of();
            int from = (int) Math.max(0, start);
            int to = (int) Math.min(list.size(), end + 1);
            return new ArrayList<>(list.subList(from, to));
        });

        when(redis.hasKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return values.containsKey(key) || hashes.containsKey(key) || lists.containsKey(key);
        });

        doAnswer(inv -> {
            String oldKey = inv.getArgument(0);
            String newKey = inv.getArgument(1);
            if (hashes.containsKey(oldKey)) hashes.put(newKey, hashes.remove(oldKey));
            if (lists.containsKey(oldKey)) lists.put(newKey, lists.remove(oldKey));
            if (values.containsKey(oldKey)) values.put(newKey, values.remove(oldKey));
            return null;
        }).when(redis).rename(anyString(), anyString());

        when(redis.delete(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            boolean removed = values.remove(key) != null | hashes.remove(key) != null | lists.remove(key) != null;
            return removed;
        });

        return redis;
    }

    @Test
    void persistsCatalogToRedisAndReusesOnRestartWithoutRescanning() throws Exception {
        Map<String, String> values = new ConcurrentHashMap<>();
        Map<String, Map<String, String>> hashes = new ConcurrentHashMap<>();
        Map<String, List<String>> lists = new ConcurrentHashMap<>();
        RedisTemplate<String, String> redis = fakeRedis(values, hashes, lists);

        IPDB ipdb = mock(IPDB.class);
        when(ipdb.catalogFingerprint()).thenReturn("city:100:1|asn:200:2|geocn:300:3");
        doAnswer(inv -> {
            Set<String> isps = inv.getArgument(0);
            Set<String> netTypes = inv.getArgument(1);
            isps.addAll(List.of("联通", "电信"));
            netTypes.addAll(List.of("宽带", "IDC"));
            return null;
        }).when(ipdb).collectGeoCnCatalogValues(any(), any());
        doAnswer(inv -> {
            Map<Long, String> asns = inv.getArgument(0);
            Map<Long, Integer> counts = inv.getArgument(1);
            asns.put(1L, "LVLT-1");
            counts.put(1L, 5);
            asns.put(4837L, "CHINA UNICOM China169 Backbone");
            counts.put(4837L, 10_000);
            asns.put(4134L, "Chinanet");
            counts.put(4134L, 20_000);
            return null;
        }).when(ipdb).collectAsnCatalog(any(), any());
        doAnswer(inv -> {
            Map<String, String> countries = inv.getArgument(0);
            Map<Long, IPDB.WorldCityEntry> cities = inv.getArgument(1);
            countries.put("CN", "中国");
            countries.put("US", "美国");
            cities.put(5128581L, new IPDB.WorldCityEntry(5128581L, "纽约", "US"));
            return null;
        }).when(ipdb).collectWorldCityCatalog(any(), any());

        IPDBManager manager = mock(IPDBManager.class);
        when(manager.getIpdb()).thenReturn(ipdb);
        TaskStatusService tasks = new TaskStatusService(new MockEnvironment());

        GeoIpCatalogService first = new GeoIpCatalogService(manager, tasks, redis, new ObjectMapper(), true);
        assertThat(first.isReady()).isTrue();
        assertThat(first.getPrefilledIsps()).containsExactly("电信", "联通");
        assertThat(first.getPrefilledNetTypes()).containsExactly("IDC", "宽带");
        // Ranked by networkCount DESC: AS4134 (20k), AS4837 (10k), AS1 (5)
        assertThat(first.searchAsns("", 0, 2))
                .extracting(GeoIpCatalogService.AsnOption::number)
                .containsExactly(4134L, 4837L);
        assertThat(first.searchAsns("", 2, 2))
                .extracting(GeoIpCatalogService.AsnOption::number)
                .containsExactly(1L);
        assertThat(first.searchAsns("AS4837", 0, 10))
                .extracting(GeoIpCatalogService.AsnOption::number)
                .containsExactly(4837L);
        assertThat(first.searchAsns("unicom", 0, 10))
                .extracting(GeoIpCatalogService.AsnOption::number)
                .containsExactly(4837L);
        assertThat(first.lookupAsnOrganization(4837L)).isEqualTo("CHINA UNICOM China169 Backbone");
        assertThat(first.lookupWorldCity(5128581L)).isEqualTo(new IPDB.WorldCityEntry(5128581L, "纽约", "US"));
        assertThat(first.searchWorldCities("US", "纽", 10))
                .extracting(GeoIpCatalogService.WorldCityOption::id)
                .containsExactly(5128581L);
        assertThat(first.searchIsps("china", 10)).contains("Chinanet", "CHINA UNICOM China169 Backbone");
        assertThat(values.get(RedisKeyConstant.GEOIP_CATALOG_FINGERPRINT.getKey()))
                .isEqualTo("city:100:1|asn:200:2|geocn:300:3");

        // Second startup with identical fingerprint should skip rescan and serve straight from Redis!
        IPDB ipdb2 = mock(IPDB.class);
        when(ipdb2.catalogFingerprint()).thenReturn("city:100:1|asn:200:2|geocn:300:3");
        IPDBManager manager2 = mock(IPDBManager.class);
        when(manager2.getIpdb()).thenReturn(ipdb2);

        GeoIpCatalogService second = new GeoIpCatalogService(manager2, tasks, redis, new ObjectMapper(), true);
        assertThat(second.isReady()).isTrue();
        assertThat(second.getCountries()).hasSize(2);
        assertThat(second.lookupAsnOrganization(4134L)).isEqualTo("Chinanet");
        assertThat(second.searchAsns("", 0, 10)).hasSize(3);
        verify(ipdb2, never()).collectGeoCnCatalogValues(any(), any());
        verify(ipdb2, never()).collectAsnCatalog(any(), any());
        verify(ipdb2, never()).collectWorldCityCatalog(any(), any());
    }
}
