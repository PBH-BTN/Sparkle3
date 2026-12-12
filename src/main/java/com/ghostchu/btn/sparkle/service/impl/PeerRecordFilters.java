package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import com.google.common.net.InetAddresses;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.CONTAINS;

final class PeerRecordFilters {
    private static final Pattern IP_OR_CIDR = Pattern.compile("([0-9a-fA-F:.]+)(?:/([0-9]{1,3}))?");

    private PeerRecordFilters() {
    }

    enum Text {
        PEER_ID("peer_id", false),
        CLIENT_NAME("peer_client_name", true),
        RULE("rule", true),
        DESCRIPTION("description", true),
        FLAGS("flags", false),
        VERSION("client_semver", false);

        private final String column;
        private final boolean ignoreCase;

        Text(String column, boolean ignoreCase) {
            this.column = column;
            this.ignoreCase = ignoreCase;
        }

        void match(QueryWrapper<?> query, String value, TextMatchMode mode, TextMatchMode legacyMode) {
            if (value == null || value.isBlank()) return;
            String text = value.strip();
            // Use an explicit escape character so even a trailing backslash is literal.
            String escaped = escape(text);
            String pattern = ((mode == null ? legacyMode : mode) == CONTAINS ? "%" : "") + escaped + "%";
            String operator = ignoreCase && mode != null ? " ILIKE " : " LIKE ";
            String predicate = column + operator + "{0} ESCAPE '!'";
            if ("N/A".equalsIgnoreCase(text)) {
                query.and(group -> group.apply(predicate, pattern).or().isNull(column).or().eq(column, ""));
            } else {
                query.apply(predicate, pattern);
            }
        }
    }

    static String escape(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    static void address(QueryWrapper<?> query, String ip, Integer port, Long torrentId) {
        if ((port != null && (port < 0 || port > 65535)) || (torrentId != null && torrentId < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_number_invalid");
        }
        query.eq(torrentId != null, "torrent_id", torrentId).eq(port != null, "peer_port", port);
        if (ip == null || ip.isBlank()) return;
        String value = ip.strip();
        var parts = IP_OR_CIDR.matcher(value);
        if (value.length() > 49 || !parts.matches() || !InetAddresses.isInetAddress(parts.group(1))
                || (parts.group(2) != null && Integer.parseInt(parts.group(2)) > (value.contains(":") ? 128 : 32))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_ip_invalid");
        }
        query.apply("peer_ip <<= {0}::inet", value);
    }
}
