package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.GeoIpPermissiveEntry;
import com.ghostchu.btn.sparkle.entity.UserappsHeartbeat;
import com.ghostchu.btn.sparkle.mapper.GeoIpPermissiveMapper;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.IPAddressUtil;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeoIpPermissiveServiceTest {

    @Test
    void matchesCountryProvinceAndCityGranularitiesWithAdministrativeSuffixes() {
        GeoIpPermissiveService service = new GeoIpPermissiveService(
                null,
                null,
                null,
                null,
                null,
                mock(TaskStatusService.class)
        );
        GeoIpPermissiveService.GeoLocationSnapshot guangzhou = new GeoIpPermissiveService.GeoLocationSnapshot(
                "CN",
                Set.of("广东省"),
                Set.of("广州市")
        );

        assertTrue(service.matches(new GeoIpPermissiveEntry()
                .setCountryCode("CN").setProvince("").setCity(""), guangzhou));
        assertTrue(service.matches(new GeoIpPermissiveEntry()
                .setCountryCode("CN").setProvince("广东").setCity(""), guangzhou));
        assertTrue(service.matches(new GeoIpPermissiveEntry()
                .setCountryCode("CN").setProvince("广东").setCity("广州"), guangzhou));
        assertFalse(service.matches(new GeoIpPermissiveEntry()
                .setCountryCode("CN").setProvince("浙江").setCity(""), guangzhou));
        assertFalse(service.matches(new GeoIpPermissiveEntry()
                .setCountryCode("US").setProvince("").setCity(""), guangzhou));
    }

    @Test
    void rendersPrivacySafePerLineCommentsForEachAddress() {
        GeoIpPermissiveService service = new GeoIpPermissiveService(
                null,
                null,
                null,
                null,
                null,
                mock(TaskStatusService.class)
        );
        GeoIpPermissiveEntry entry = new GeoIpPermissiveEntry()
                .setCountryCode("CN")
                .setProvince("广东省")
                .setCity("广州市");

        String content = service.renderContent(
                entry,
                List.of(IPAddressUtil.getIPAddress("192.0.2.10")),
                List.of(IPAddressUtil.getIPAddress("2001:db8::1"))
        );

        assertEquals(
                """
                192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省 / 广州市
                2001:db8::1 # Sparkle3 GeoIP 宽容 | CN 广东省 / 广州市""",
                content
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void generatesDeduplicatedHeartbeatIpsPreferringMostSpecificRegion() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                GeoIpPermissiveEntry.class
        );
        GeoIpPermissiveMapper entryMapper = mock(GeoIpPermissiveMapper.class);
        UserAppsHeartbeatMapper heartbeatMapper = mock(UserAppsHeartbeatMapper.class);
        AnalyseModuleConfigService moduleConfig = mock(AnalyseModuleConfigService.class);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);

        var catalog = mock(GeoIpCatalogService.class);
        var division = mock(GeoIpCatalogService.CnDivision.class);
        when(division.province()).thenReturn("广东省");
        when(division.city()).thenReturn("广州市");
        when(catalog.lookupCnDivision(4401L)).thenReturn(division);
        GeoIpPermissiveService service = new GeoIpPermissiveService(
                null,
                catalog,
                heartbeatMapper,
                moduleConfig,
                redis,
                mock(TaskStatusService.class)
        );
        ReflectionTestUtils.setField(service, "baseMapper", entryMapper);

        GeoIpPermissiveEntry provinceEntry = new GeoIpPermissiveEntry()
                .setId(1L).setCountryCode("CN").setProvince("广东省").setCity("").setEnabled(true);
        GeoIpPermissiveEntry cityEntry = new GeoIpPermissiveEntry()
                .setId(2L).setCountryCode("CN").setProvince("广东省").setCity("广州市").setEnabled(true);

        when(moduleConfig.isEnabled(GeoIpPermissiveService.MODULE_ID)).thenReturn(true);
        when(moduleConfig.durationMillis(eq(GeoIpPermissiveService.MODULE_ID), eq("duration"), any(Long.class)))
                .thenReturn(3_600_000L);
        when(entryMapper.selectList(any(Wrapper.class))).thenReturn(List.of(provinceEntry, cityEntry));

        IPGeoData gzGeo = new IPGeoData(
                new IPGeoData.CityData("广东省 广州市", 4401L, "广东省", "广州市", null, null),
                new IPGeoData.CountryData("中国", "CN"),
                null,
                null
        );
        IPGeoData szGeo = new IPGeoData(
                new IPGeoData.CityData("广东省 深圳市", 4403L, "广东省", "深圳市", null, null),
                new IPGeoData.CountryData("中国", "CN"),
                null,
                null
        );
        IPGeoData jpGeo = new IPGeoData(
                new IPGeoData.CityData("Tokyo", 1L, null, null, null, null),
                new IPGeoData.CountryData("Japan", "JP"),
                null,
                null
        );

        when(heartbeatMapper.selectActiveHeartbeatsBatch(any(), any(), isNull(), anyInt())).thenReturn(List.of(
                new UserappsHeartbeat().setId(-100L).setUserappId(10L)
                        .setIp(InetAddress.ofLiteral("192.0.2.10")).setGeoip(StoredPeerGeoIp.from(gzGeo)).setLastSeenAt(OffsetDateTime.now()),
                new UserappsHeartbeat().setId(-50L).setUserappId(11L)
                        .setIp(InetAddress.ofLiteral("192.0.2.10")).setGeoip(StoredPeerGeoIp.from(gzGeo)).setLastSeenAt(OffsetDateTime.now()),
                new UserappsHeartbeat().setId(10L).setUserappId(12L)
                        .setIp(InetAddress.ofLiteral("2001:db8::1")).setGeoip(StoredPeerGeoIp.from(szGeo))
                        .setLegacyCity(szGeo.getCity()).setLastSeenAt(OffsetDateTime.now()),
                new UserappsHeartbeat().setId(20L).setUserappId(13L)
                        .setIp(InetAddress.ofLiteral("198.51.100.5")).setGeoip(StoredPeerGeoIp.from(jpGeo)).setLastSeenAt(OffsetDateTime.now())
        ));

        service.generateScheduled();

        verify(values).set(
                eq(RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey()),
                eq("""
                        192.0.2.10 # Sparkle3 GeoIP 宽容 | CN 广东省 / 广州市
                        2001:db8::1 # Sparkle3 GeoIP 宽容 | CN 广东省""")
        );
        assertEquals(2, service.status().enabledEntries());
        assertEquals(1, service.status().ipv4Count());
        assertEquals(1, service.status().ipv6Count());
    }

    @Test
    @SuppressWarnings("unchecked")
    void clearsCombinedOutputWhenModuleIsDisabled() {
        AnalyseModuleConfigService moduleConfig = mock(AnalyseModuleConfigService.class);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        when(moduleConfig.isEnabled(GeoIpPermissiveService.MODULE_ID)).thenReturn(false);

        GeoIpPermissiveService service = new GeoIpPermissiveService(
                null,
                null,
                mock(UserAppsHeartbeatMapper.class),
                moduleConfig,
                redis,
                mock(TaskStatusService.class)
        );

        service.generateScheduled();

        verify(redis).delete(List.of(
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey(),
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VERSION.getKey()
        ));
    }
}
