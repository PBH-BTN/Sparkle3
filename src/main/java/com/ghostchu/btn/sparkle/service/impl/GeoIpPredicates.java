package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ghostchu.btn.sparkle.controller.ui.dto.GeoIpFilter;
import com.google.common.net.InetAddresses;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

/** Fixed paths mirror the fields persisted from IPGeoData. Only the values come from the request. */
final class GeoIpPredicates {
    private enum Kind { TEXT, ISO, CITY_ID, ASN, ADDRESS, PREFIX_LENGTH }

    private final QueryWrapper<?> query;
    private final ObjectNode exact = JsonNodeFactory.instance.objectNode();

    private GeoIpPredicates(QueryWrapper<?> query) {
        this.query = query;
    }

    static void apply(QueryWrapper<?> query, GeoIpFilter filter) {
        if (filter == null) return;
        var geo = new GeoIpPredicates(query);
        geo.field("country,iso", filter.countryIso(), Kind.ISO);
        geo.field("country,name", filter.countryName(), Kind.TEXT);
        geo.field("city,iso", filter.cityIso(), Kind.CITY_ID);
        geo.field("city,name", filter.cityName(), Kind.TEXT);
        geo.field("city,cnProvince", filter.cnProvince(), Kind.TEXT);
        geo.field("city,cnCity", filter.cnCity(), Kind.TEXT);
        geo.field("city,cnDistricts", filter.cnDistricts(), Kind.TEXT);
        geo.field("as,number", filter.asNumber(), Kind.ASN);
        geo.field("as,organization", filter.asOrganization(), Kind.TEXT);
        geo.field("as,ipAddress", filter.asIpAddress(), Kind.ADDRESS);
        geo.field("as,network,ipAddress", filter.asNetworkAddress(), Kind.ADDRESS);
        geo.field("as,network,prefixLength", filter.asNetworkPrefixLength(), Kind.PREFIX_LENGTH);
        geo.field("network,isp", filter.isp(), Kind.TEXT);
        geo.field("network,netType", filter.netType(), Kind.TEXT);
        // A single containment predicate can use the existing JSONB GIN indexes.
        if (!geo.exact.isEmpty()) query.apply("peer_geoip @> {0}::jsonb", geo.exact.toString());
    }

    private void field(String path, String raw, Kind kind) {
        if (raw == null || raw.isBlank()) return;
        String value = raw.strip();
        if (value.length() > 255 || value.indexOf(0) >= 0) throw invalid();
        String expression = "(peer_geoip #>> '{" + path + "}')";
        if ("N/A".equalsIgnoreCase(value)) {
            query.apply("COALESCE(" + expression + ", '') = ''");
            return;
        }
        switch (kind) {
            case TEXT -> query.apply(expression + " ILIKE {0} ESCAPE '!'", "%" + PeerRecordFilters.escape(value) + "%");
            case ADDRESS -> {
                if (value.contains("%") || !InetAddresses.isInetAddress(value)) throw invalid();
                // inet compares equivalent IPv6 spellings. Invalid historical values must not abort the page.
                query.apply("CASE WHEN pg_input_is_valid(" + expression + ", 'inet') THEN "
                        + expression + "::inet END = {0}::inet", value);
            }
            case ISO -> {
                if (!value.matches("[a-zA-Z]{2}")) throw invalid();
                exact.putObject("country").put("iso", value.toUpperCase(Locale.ROOT));
            }
            case ASN, CITY_ID, PREFIX_LENGTH -> {
                if (kind == Kind.ASN && value.regionMatches(true, 0, "AS", 0, 2)) value = value.substring(2);
                if (!value.matches("[0-9]{1,10}")) throw invalid();
                long number = Long.parseLong(value);
                if (number > (kind == Kind.PREFIX_LENGTH ? 128 : 4_294_967_295L)) throw invalid();
                String[] keys = path.split(",");
                ObjectNode parent = exact;
                for (int i = 0; i < keys.length - 1; i++) parent = parent.withObjectProperty(keys[i]);
                parent.put(keys[keys.length - 1], number);
            }
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_geo_invalid");
    }
}
