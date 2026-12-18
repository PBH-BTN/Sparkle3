package com.ghostchu.btn.sparkle.util.ipdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.Nullable;

@AllArgsConstructor
@NoArgsConstructor
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public final class IPGeoData {
    @Schema(description = "City and regional metadata, when available.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    @Nullable
    private CityData city;
    @Schema(description = "Country metadata, when available.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    @Nullable
    private CountryData country;
    @Schema(description = "Autonomous system information, when available.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    @Nullable
    private ASData as;
    @Schema(description = "Provider and connection information, when available.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    @Nullable
    private NetworkData network;

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class CityData {
        @Schema(description = "City name provided by the geolocation database.", nullable = true)
        @Nullable
        private String name;

        @Schema(description = "Numeric city ID assigned by the geolocation database.", nullable = true)
        @Nullable
        private Long iso;

        @Schema(description = "Province or region reported by the China geolocation provider.", nullable = true)
        @Nullable
        private String cnProvince;

        @Schema(description = "City name reported by the China geolocation provider.", nullable = true)
        @Nullable
        private String cnCity;

        @Schema(description = "District name reported by the China geolocation provider.", nullable = true)
        @Nullable
        private String cnDistricts;

        @com.fasterxml.jackson.annotation.JsonIgnore
        @Nullable
        private String subdivisionIso;

        @com.fasterxml.jackson.annotation.JsonIgnore
        @Nullable
        private Long maxmindGeoNameId;

        public CityData(
                @Nullable String name,
                @Nullable Long iso,
                @Nullable String cnProvince,
                @Nullable String cnCity,
                @Nullable String cnDistricts,
                @Nullable String subdivisionIso
        ) {
            this(name, iso, cnProvince, cnCity, cnDistricts, subdivisionIso, null);
        }

        public CityData merge(CityData other, boolean overwrite) {
            if (other.name != null) {
                this.name = this.name == null ? other.name : (overwrite ? other.name : this.name);
            }
            if (other.iso != null) {
                this.iso = this.iso == null ? other.iso : (overwrite ? other.iso : this.iso);
            }
            if (other.cnProvince != null) {
                this.cnProvince = this.cnProvince == null ? other.cnProvince : (overwrite ? other.cnProvince : this.cnProvince);
            }
            if (other.cnCity != null) {
                this.cnCity = this.cnCity == null ? other.cnCity : (overwrite ? other.cnCity : this.cnCity);
            }
            if (other.cnDistricts != null) {
                this.cnDistricts = this.cnDistricts == null ? other.cnDistricts : (overwrite ? other.cnDistricts : this.cnDistricts);
            }
            return this;
        }
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class CountryData {
        @Schema(description = "Country name provided by the geolocation database.", nullable = true)
        @Nullable
        private String name;
        @Schema(description = "ISO 3166-1 alpha-2 country code.", nullable = true)
        @Nullable
        private String iso;

        public CountryData merge(CountryData other, boolean overwrite) {
            if (other.name != null) {
                this.name = this.name == null ? other.name : (overwrite ? other.name : this.name);
            }
            if (other.iso != null) {
                this.iso = this.iso == null ? other.iso : (overwrite ? other.iso : this.iso);
            }
            return this;
        }

    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ASData {
        @Schema(description = "Numeric autonomous system number.", nullable = true)
        @Nullable
        private Long number;
        @Schema(description = "Organization associated with the autonomous system.", nullable = true)
        @Nullable
        private String organization;
        @Schema(description = "IP address from the autonomous system lookup.", nullable = true)
        @Nullable
        private String ipAddress;
        @Schema(description = "Network information from the autonomous system lookup, when available.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        @Nullable
        private ASNetwork network;

        public ASData mergeFrom(ASData other, boolean overwrite) {
            if (other.number != null) {
                this.number = this.number == null ? other.number : (overwrite ? other.number : this.number);
            }
            if (other.organization != null) {
                this.organization = this.organization == null ? other.organization : (overwrite ? other.organization : this.organization);
            }
            if (other.ipAddress != null) {
                this.ipAddress = this.ipAddress == null ? other.ipAddress : (overwrite ? other.ipAddress : this.ipAddress);
            }
            if (other.network != null) {
                this.network = this.network == null ? other.network : this.network.mergeFrom(other.network, overwrite);
            }
            return this;
        }

        @AllArgsConstructor
        @NoArgsConstructor
        @Data
        public static final class ASNetwork {
            @Schema(description = "Network address in IPv4 or IPv6 text form.", nullable = true)
            @Nullable
            private String ipAddress;
            @Schema(description = "Prefix length of the reported network.", nullable = true)
            @Nullable
            private Integer prefixLength;

            public ASNetwork mergeFrom(ASNetwork other, boolean overwrite) {
                if (other.ipAddress != null) {
                    this.ipAddress = this.ipAddress == null ? other.ipAddress : (overwrite ? other.ipAddress : this.ipAddress);
                }
                if (other.prefixLength != null) {
                    this.prefixLength = this.prefixLength == null ? other.prefixLength : (overwrite ? other.prefixLength : this.prefixLength);
                }
                return this;
            }
        }
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class NetworkData {
        @Schema(description = "Internet service provider name.", nullable = true)
        @Nullable
        private String isp;
        @Schema(description = "Provider-supplied network or connection classification.", nullable = true)
        @Nullable
        private String netType;

        public NetworkData mergeFrom(NetworkData other, boolean overwrite) {
            if (other.isp != null) {
                this.isp = this.isp == null ? other.isp : (overwrite ? other.isp : this.isp);
            }
            if (other.netType != null) {
                this.netType = this.netType == null ? other.netType : (overwrite ? other.netType : this.netType);
            }
            return this;
        }
    }

    public IPGeoData mergeFrom(IPGeoData other, boolean overwrite) {
        if (other.city != null) {
            this.city = this.city == null ? other.city : this.city.merge(other.city, overwrite);
        }
        if (other.country != null) {
            this.country = this.country == null ? other.country : this.country.merge(other.country, overwrite);
        }
        if (other.as != null) {
            this.as = this.as == null ? other.as : this.as.mergeFrom(other.as, overwrite);
        }
        if (other.network != null) {
            this.network = this.network == null ? other.network : this.network.mergeFrom(other.network, overwrite);
        }
        return this;
    }
}
