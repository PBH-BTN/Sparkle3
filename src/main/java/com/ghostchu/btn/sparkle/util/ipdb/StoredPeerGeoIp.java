package com.ghostchu.btn.sparkle.util.ipdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.util.Locale;

/**
 * Compact database persistence representation for {@code peer_geoip} in
 * {@code swarm_tracker} and {@code ban_history}.
 *
 * <p>Serialization always writes the compact layout:
 * {@code {"as": 4837, "city": 410522, "country": "CN", "network": {"isp": "联通", "netType": "宽带"}}}.
 * Deserialization accepts both the compact layout and legacy nested {@link IPGeoData} JSONB rows.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonDeserialize(using = StoredPeerGeoIp.Deserializer.class)
public final class StoredPeerGeoIp implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Nullable
    private Long as;

    @Nullable
    private Long city;

    @Nullable
    private String country;

    @Nullable
    private NetworkData network;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class NetworkData implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;

        @Nullable
        private String isp;

        @Nullable
        private String netType;

        public boolean isEmpty() {
            return isBlank(isp) && isBlank(netType);
        }
    }

    @Nullable
    public static StoredPeerGeoIp from(@Nullable IPGeoData geoData) {
        if (geoData == null) {
            return null;
        }
        String countryIso = normalizeCountry(geoData.getCountry() == null ? null : geoData.getCountry().getIso());
        Long asNumber = geoData.getAs() == null ? null : geoData.getAs().getNumber();
        Long cityCode = resolveCityCode(countryIso, geoData.getCity());
        NetworkData networkData = null;
        if (geoData.getNetwork() != null) {
            String isp = trimToNull(geoData.getNetwork().getIsp());
            String netType = trimToNull(geoData.getNetwork().getNetType());
            if (isp != null || netType != null) {
                networkData = new NetworkData(isp, netType);
            }
        }
        if (asNumber == null && cityCode == null && countryIso == null && networkData == null) {
            return null;
        }
        return new StoredPeerGeoIp(asNumber, cityCode, countryIso, networkData);
    }

    @Nullable
    private static Long resolveCityCode(@Nullable String countryIso, @Nullable IPGeoData.CityData city) {
        if (city == null) {
            return null;
        }
        Long code;
        if ("CN".equals(countryIso)) {
            code = city.getIso();
        } else {
            code = city.getMaxmindGeoNameId() != null ? city.getMaxmindGeoNameId() : city.getIso();
        }
        return (code == null || code <= 0L) ? null : code;
    }

    @Nullable
    public static String normalizeCountry(@Nullable String raw) {
        String trimmed = trimToNull(raw);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    @Nullable
    private static String trimToNull(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isBlank(@Nullable String raw) {
        return raw == null || raw.isBlank();
    }

    public static final class Deserializer extends JsonDeserializer<StoredPeerGeoIp> {
        @Override
        public StoredPeerGeoIp deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            if (root == null || root.isNull() || !root.isObject()) {
                return null;
            }
            Long asNumber = readLong(root.get("as"), "number");
            Long cityCode = readLong(root.get("city"), "iso");
            if (cityCode != null && cityCode <= 0L) {
                cityCode = null;
            }
            String countryIso = normalizeCountry(readText(root.get("country"), "iso"));
            NetworkData networkData = readNetwork(root.get("network"));
            if (asNumber == null && cityCode == null && countryIso == null && networkData == null) {
                return new StoredPeerGeoIp();
            }
            return new StoredPeerGeoIp(asNumber, cityCode, countryIso, networkData);
        }

        @Nullable
        private static Long readLong(@Nullable JsonNode node, String legacyField) {
            if (node == null || node.isNull()) {
                return null;
            }
            if (node.isIntegralNumber()) {
                return node.asLong();
            }
            if (node.isTextual()) {
                return parseLongOrNull(node.asText());
            }
            if (node.isObject()) {
                JsonNode nested = node.get(legacyField);
                if (nested == null || nested.isNull()) {
                    return null;
                }
                if (nested.isIntegralNumber()) {
                    return nested.asLong();
                }
                if (nested.isTextual()) {
                    return parseLongOrNull(nested.asText());
                }
            }
            return null;
        }

        @Nullable
        private static String readText(@Nullable JsonNode node, String legacyField) {
            if (node == null || node.isNull()) {
                return null;
            }
            if (node.isTextual()) {
                return trimToNull(node.asText());
            }
            if (node.isObject()) {
                JsonNode nested = node.get(legacyField);
                if (nested != null && nested.isTextual()) {
                    return trimToNull(nested.asText());
                }
            }
            return null;
        }

        @Nullable
        private static NetworkData readNetwork(@Nullable JsonNode node) {
            if (node == null || node.isNull() || !node.isObject()) {
                return null;
            }
            String isp = node.hasNonNull("isp") ? trimToNull(node.get("isp").asText()) : null;
            String netType = node.hasNonNull("netType") ? trimToNull(node.get("netType").asText()) : null;
            if (isp == null && netType == null) {
                return null;
            }
            return new NetworkData(isp, netType);
        }

        @Nullable
        private static Long parseLongOrNull(@Nullable String raw) {
            String trimmed = trimToNull(raw);
            if (trimmed == null) {
                return null;
            }
            try {
                return Long.parseLong(trimmed);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
