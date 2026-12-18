package com.ghostchu.btn.sparkle.util.ipdb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StoredPeerGeoIpTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializesToCompactFormat() throws Exception {
        IPGeoData geo = new IPGeoData(
                new IPGeoData.CityData("河南省 安阳市 安阳县", 410522L, "河南省", "安阳市", "安阳县", null, 1817993L),
                new IPGeoData.CountryData("中国", "cn"),
                new IPGeoData.ASData(4837L, "CHINA UNICOM China169 Backbone", "2408:8220::1",
                        new IPGeoData.ASData.ASNetwork("2408:8220:3400::", 40)),
                new IPGeoData.NetworkData("联通", "宽带")
        );

        StoredPeerGeoIp stored = StoredPeerGeoIp.from(geo);
        assertThat(stored).isNotNull();
        JsonNode json = mapper.readTree(mapper.writeValueAsString(stored));

        assertThat(json.get("as").asLong()).isEqualTo(4837L);
        assertThat(json.get("city").asLong()).isEqualTo(410522L);
        assertThat(json.get("country").asText()).isEqualTo("CN");
        assertThat(json.get("network").get("isp").asText()).isEqualTo("联通");
        assertThat(json.get("network").get("netType").asText()).isEqualTo("宽带");
        assertThat(json.size()).isEqualTo(4);
    }

    @Test
    void usesMaxMindGeoNameIdWhenCountryIsNotCn() {
        IPGeoData twGeo = new IPGeoData(
                new IPGeoData.CityData("台湾省 台北市", 710100L, "台湾省", "台北市", null, null, 1668341L),
                new IPGeoData.CountryData("中国台湾", "TW"),
                new IPGeoData.ASData(3462L, "Chunghwa Telecom", null, null),
                new IPGeoData.NetworkData("中华电信", "宽带")
        );

        StoredPeerGeoIp stored = StoredPeerGeoIp.from(twGeo);
        assertThat(stored).isNotNull();
        assertThat(stored.getCountry()).isEqualTo("TW");
        assertThat(stored.getCity()).isEqualTo(1668341L);
        assertThat(stored.getAs()).isEqualTo(3462L);
    }

    @Test
    void deserializesBothCompactAndLegacyJson() throws Exception {
        String compactJson = """
                {"as":4837,"city":410522,"country":"CN","network":{"isp":"联通","netType":"宽带"}}
                """;
        String legacyJson = """
                {
                  "as": {"number": 4837, "network": {"ipAddress": "2408:8220:3400::", "prefixLength": 40},
                         "ipAddress": "2408:8220::1", "organization": "CHINA UNICOM"},
                  "city": {"iso": 410522, "name": "河南省 安阳市 安阳县", "cnCity": "安阳市", "cnProvince": "河南省", "cnDistricts": "安阳县"},
                  "country": {"iso": "CN", "name": "中国"},
                  "network": {"isp": "联通", "netType": "宽带"}
                }
                """;

        StoredPeerGeoIp fromCompact = mapper.readValue(compactJson, StoredPeerGeoIp.class);
        StoredPeerGeoIp fromLegacy = mapper.readValue(legacyJson, StoredPeerGeoIp.class);

        assertThat(fromCompact).isEqualTo(fromLegacy);
        assertThat(fromCompact.getAs()).isEqualTo(4837L);
        assertThat(fromCompact.getCity()).isEqualTo(410522L);
        assertThat(fromCompact.getCountry()).isEqualTo("CN");
        assertThat(fromCompact.getNetwork()).isEqualTo(new StoredPeerGeoIp.NetworkData("联通", "宽带"));
    }
}
