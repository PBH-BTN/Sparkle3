package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ghostchu.btn.sparkle.controller.ui.dto.GeoIpFilter;
import com.ghostchu.btn.sparkle.service.GeoIpCatalogService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Fixed JSONB predicates for compact {@code StoredPeerGeoIp} rows with backward compatibility
 * for legacy nested {@code IPGeoData} rows. Only the bound values come from the request.
 */
final class GeoIpPredicates {
    private final QueryWrapper<?> query;

    private GeoIpPredicates(QueryWrapper<?> query) {
        this.query = query;
    }

    static void apply(QueryWrapper<?> query, GeoIpFilter filter) {
        if (filter == null) return;
        var geo = new GeoIpPredicates(query);
        String normalizedCountry = geo.country(filter.countryIso());
        geo.city(filter.cityIso(), normalizedCountry);
        geo.asn(filter.asNumber());
        geo.networkText("network,isp", filter.isp());
        geo.networkText("network,netType", filter.netType());
    }

    private String country(String raw) {
        String value = normalize(raw);
        if (value == null) return null;
        if ("N/A".equalsIgnoreCase(value)) {
            query.apply("COALESCE(CASE WHEN jsonb_typeof(peer_geoip -> 'country') = 'object' "
                    + "THEN peer_geoip #>> '{country,iso}' ELSE peer_geoip ->> 'country' END, '') = ''");
            return null;
        }
        if (!value.matches("[a-zA-Z]{2}")) throw invalid();
        String iso = value.toUpperCase(Locale.ROOT);
        ObjectNode compact = JsonNodeFactory.instance.objectNode().put("country", iso);
        ObjectNode legacy = JsonNodeFactory.instance.objectNode();
        legacy.putObject("country").put("iso", iso);
        query.apply("(peer_geoip @> {0}::jsonb OR peer_geoip @> {1}::jsonb)", compact.toString(), legacy.toString());
        return iso;
    }

    private void city(String raw, String countryIso) {
        String value = normalize(raw);
        if (value == null) return;
        if ("N/A".equalsIgnoreCase(value)) {
            query.apply("COALESCE(CASE WHEN jsonb_typeof(peer_geoip -> 'city') = 'object' "
                    + "THEN peer_geoip #>> '{city,iso}' ELSE peer_geoip ->> 'city' END, '') = ''");
            return;
        }
        if (!value.matches("[0-9]{1,10}")) throw invalid();
        long number = Long.parseLong(value);
        if (number <= 0L || number > 4_294_967_295L) throw invalid();

        if (countryIso == null || "CN".equals(countryIso)) {
            List<Long> expanded = GeoIpCatalogService.expandStaticCnDivisionCodes(number);
            if (expanded.size() > 1) {
                String csv = expanded.stream().map(Object::toString).collect(Collectors.joining(","));
                query.apply("COALESCE(CASE WHEN jsonb_typeof(peer_geoip -> 'city') = 'object' "
                        + "THEN peer_geoip #>> '{city,iso}' ELSE peer_geoip ->> 'city' END, '') "
                        + "= ANY(string_to_array({0}, ','))", csv);
                return;
            }
        }

        ObjectNode compact = JsonNodeFactory.instance.objectNode().put("city", number);
        ObjectNode legacy = JsonNodeFactory.instance.objectNode();
        legacy.putObject("city").put("iso", number);
        query.apply("(peer_geoip @> {0}::jsonb OR peer_geoip @> {1}::jsonb)", compact.toString(), legacy.toString());
    }

    private void asn(String raw) {
        String value = normalize(raw);
        if (value == null) return;
        if ("N/A".equalsIgnoreCase(value)) {
            query.apply("COALESCE(CASE WHEN jsonb_typeof(peer_geoip -> 'as') = 'object' "
                    + "THEN peer_geoip #>> '{as,number}' ELSE peer_geoip ->> 'as' END, '') = ''");
            return;
        }
        if (value.regionMatches(true, 0, "AS", 0, 2)) value = value.substring(2);
        if (!value.matches("[0-9]{1,10}")) throw invalid();
        long number = Long.parseLong(value);
        if (number > 4_294_967_295L) throw invalid();

        ObjectNode compact = JsonNodeFactory.instance.objectNode().put("as", number);
        ObjectNode legacy = JsonNodeFactory.instance.objectNode();
        legacy.putObject("as").put("number", number);
        query.apply("(peer_geoip @> {0}::jsonb OR peer_geoip @> {1}::jsonb)", compact.toString(), legacy.toString());
    }

    private void networkText(String path, String raw) {
        String value = normalize(raw);
        if (value == null) return;
        String expression = "(peer_geoip #>> '{" + path + "}')";
        if ("N/A".equalsIgnoreCase(value)) {
            query.apply("COALESCE(" + expression + ", '') = ''");
            return;
        }
        query.apply(expression + " ILIKE {0} ESCAPE '!'", "%" + PeerRecordFilters.escape(value) + "%");
    }

    private static String normalize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.strip();
        if (value.length() > 255 || value.indexOf(0) >= 0) throw invalid();
        return value;
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_geo_invalid");
    }
}
