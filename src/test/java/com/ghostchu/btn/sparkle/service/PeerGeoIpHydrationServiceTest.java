package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.util.LazyLoad;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PeerGeoIpHydrationServiceTest {
    @Test
    void hydratesCnDivisionAndLiveAsNetwork() throws Exception {
        GeoIpCatalogService catalog = new GeoIpCatalogService(
                Map.of("CN", "中国", "US", "美国"),
                Map.of(5128581L, new IPDB.WorldCityEntry(5128581L, "纽约", "US")),
                Map.of(4837L, "CHINA UNICOM China169 Backbone"),
                Set.of("联通", "电信"),
                Set.of("宽带", "数据中心")
        );
        IPDBManager ipdbManager = mock(IPDBManager.class);
        InetAddress peerIp = InetAddress.getByName("2408:8220:3423:7030:ee60:73ff:fe43:ee3e");
        IPGeoData live = new IPGeoData();
        live.setAs(new IPGeoData.ASData(
                4837L,
                "CHINA UNICOM China169 Backbone",
                peerIp.getHostAddress(),
                new IPGeoData.ASData.ASNetwork("2408:8220:3400:0:0:0:0:0", 40)
        ));
        when(ipdbManager.queryIPDB(peerIp)).thenReturn(new IPDBManager.IPDBResponse(new LazyLoad<>(() -> live)));

        PeerGeoIpHydrationService hydration = new PeerGeoIpHydrationService(catalog, ipdbManager);
        StoredPeerGeoIp stored = new StoredPeerGeoIp(
                4837L, 410522L, "CN", new StoredPeerGeoIp.NetworkData("联通", "宽带")
        );

        IPGeoData hydrated = hydration.hydrate(stored, peerIp);
        assertThat(hydrated).isNotNull();
        assertThat(hydrated.getCountry()).isEqualTo(new IPGeoData.CountryData("中国", "CN"));
        assertThat(hydrated.getCity().getIso()).isEqualTo(410522L);
        assertThat(hydrated.getCity().getCnProvince()).isEqualTo("河南省");
        assertThat(hydrated.getCity().getCnCity()).isEqualTo("安阳市");
        assertThat(hydrated.getCity().getCnDistricts()).isEqualTo("安阳县");
        assertThat(hydrated.getCity().getName()).isEqualTo("河南省 安阳市 安阳县");
        assertThat(hydrated.getAs().getNumber()).isEqualTo(4837L);
        assertThat(hydrated.getAs().getOrganization()).isEqualTo("CHINA UNICOM China169 Backbone");
        assertThat(hydrated.getAs().getNetwork().getPrefixLength()).isEqualTo(40);
        assertThat(hydrated.getNetwork()).isEqualTo(new IPGeoData.NetworkData("联通", "宽带"));
    }

    @Test
    void hydratesNonCnCityAndResolvesDashboardLabels() {
        GeoIpCatalogService catalog = new GeoIpCatalogService(
                Map.of("CN", "中国", "US", "美国"),
                Map.of(5128581L, new IPDB.WorldCityEntry(5128581L, "纽约", "US")),
                Map.of(13335L, "CLOUDFLARENET"),
                Set.of("联通"),
                Set.of("宽带")
        );
        PeerGeoIpHydrationService hydration = new PeerGeoIpHydrationService(catalog, null);
        StoredPeerGeoIp stored = new StoredPeerGeoIp(
                13335L, 5128581L, "US", new StoredPeerGeoIp.NetworkData("CLOUDFLARENET", null)
        );

        IPGeoData hydrated = hydration.hydrate(stored, (InetAddress) null);
        assertThat(hydrated).isNotNull();
        assertThat(hydrated.getCountry()).isEqualTo(new IPGeoData.CountryData("美国", "US"));
        assertThat(hydrated.getCity().getIso()).isEqualTo(5128581L);
        assertThat(hydrated.getCity().getName()).isEqualTo("纽约");
        assertThat(hydrated.getCity().getCnProvince()).isNull();
        assertThat(hydrated.getAs().getOrganization()).isEqualTo("CLOUDFLARENET");

        assertThat(catalog.resolveDashboardCityLabel("__geo__:CN:4105")).isEqualTo("安阳市");
        assertThat(catalog.resolveDashboardCityLabel("__geo__:US:5128581")).isEqualTo("纽约");
        assertThat(catalog.resolveDashboardCityLabel("__geo_country__:US")).isEqualTo("美国");
        assertThat(catalog.resolveDashboardCityLabel("北京市")).isEqualTo("北京市");
        assertThat(catalog.expandCnDivisionCodes(4105L)).contains(4105L, 410522L);
    }
}
