package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import com.google.common.net.InetAddresses;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.net.InetAddress;

/**
 * Hydrates compact {@link StoredPeerGeoIp} records back into full {@link IPGeoData}
 * objects for UI display and exports by consulting {@link GeoIpCatalogService} and
 * {@link IPDBManager}.
 */
@Service
@RequiredArgsConstructor
public class PeerGeoIpHydrationService {
    private final GeoIpCatalogService catalog;
    private final IPDBManager ipdbManager;

    @Nullable
    public IPGeoData hydrate(@Nullable StoredPeerGeoIp stored, @Nullable String peerIp) {
        InetAddress address = null;
        if (peerIp != null && !peerIp.isBlank() && InetAddresses.isInetAddress(peerIp.trim())) {
            address = InetAddresses.forString(peerIp.trim());
        }
        return hydrate(stored, address);
    }

    @Nullable
    public IPGeoData hydrate(@Nullable StoredPeerGeoIp stored, @Nullable InetAddress peerIp) {
        if (stored == null) {
            return null;
        }
        if (stored.getAs() == null
                && stored.getCity() == null
                && stored.getCountry() == null
                && (stored.getNetwork() == null || stored.getNetwork().isEmpty())) {
            return null;
        }

        IPGeoData liveGeo = null;
        if (peerIp != null && ipdbManager != null) {
            var response = ipdbManager.queryIPDB(peerIp);
            if (response != null && response.geoData() != null) {
                liveGeo = response.geoData().get();
            }
        }

        IPGeoData result = new IPGeoData();

        // 1. Country
        String countryIso = StoredPeerGeoIp.normalizeCountry(stored.getCountry());
        if (countryIso != null) {
            String countryName = catalog.lookupCountryName(countryIso);
            if (countryName == null && liveGeo != null && liveGeo.getCountry() != null
                    && countryIso.equalsIgnoreCase(liveGeo.getCountry().getIso())) {
                countryName = liveGeo.getCountry().getName();
            }
            result.setCountry(new IPGeoData.CountryData(countryName, countryIso));
        }

        // 2. City
        Long cityCode = stored.getCity();
        if (cityCode != null && cityCode > 0L) {
            if ("CN".equals(countryIso)) {
                GeoIpCatalogService.CnDivision division = catalog.lookupCnDivision(cityCode);
                if (division != null) {
                    result.setCity(new IPGeoData.CityData(
                            division.fullName(),
                            cityCode,
                            division.province(),
                            division.city(),
                            division.district(),
                            null
                    ));
                } else if (liveGeo != null && liveGeo.getCity() != null) {
                    IPGeoData.CityData liveCity = liveGeo.getCity();
                    result.setCity(new IPGeoData.CityData(
                            liveCity.getName(),
                            cityCode,
                            liveCity.getCnProvince(),
                            liveCity.getCnCity(),
                            liveCity.getCnDistricts(),
                            null
                    ));
                } else {
                    result.setCity(new IPGeoData.CityData(null, cityCode, null, null, null, null));
                }
            } else {
                IPDB.WorldCityEntry worldCity = catalog.lookupWorldCity(cityCode);
                if (worldCity != null) {
                    result.setCity(new IPGeoData.CityData(worldCity.name(), cityCode, null, null, null, null));
                } else if (liveGeo != null && liveGeo.getCity() != null) {
                    result.setCity(new IPGeoData.CityData(liveGeo.getCity().getName(), cityCode, null, null, null, null));
                } else {
                    result.setCity(new IPGeoData.CityData(null, cityCode, null, null, null, null));
                }
            }
        }

        // 3. AS (hydrate organization from catalog and network/ipAddress from live MMDB lookup)
        Long storedAs = stored.getAs();
        IPGeoData.ASData liveAs = liveGeo == null ? null : liveGeo.getAs();
        if (storedAs != null) {
            String org = catalog.lookupAsnOrganization(storedAs);
            String ipAddress = null;
            IPGeoData.ASData.ASNetwork asNetwork = null;
            if (liveAs != null) {
                if (org == null && storedAs.equals(liveAs.getNumber())) {
                    org = liveAs.getOrganization();
                }
                ipAddress = liveAs.getIpAddress();
                if (liveAs.getNetwork() != null) {
                    asNetwork = new IPGeoData.ASData.ASNetwork(
                            liveAs.getNetwork().getIpAddress(),
                            liveAs.getNetwork().getPrefixLength()
                    );
                }
            }
            if (ipAddress == null && peerIp != null) {
                ipAddress = peerIp.getHostAddress();
            }
            result.setAs(new IPGeoData.ASData(storedAs, org, ipAddress, asNetwork));
        } else if (liveAs != null) {
            result.setAs(liveAs);
        }

        // 4. Network (kept verbatim from stored DB record)
        if (stored.getNetwork() != null && !stored.getNetwork().isEmpty()) {
            result.setNetwork(new IPGeoData.NetworkData(
                    stored.getNetwork().getIsp(),
                    stored.getNetwork().getNetType()
            ));
        }

        return result;
    }
}
