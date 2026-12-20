package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import com.google.common.net.InetAddresses;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.CONTAINS;
import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.PREFIX;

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

        /**
         * Uses PostgreSQL's {@code varchar_pattern_ops} range operators ({@code ~>=~} and {@code ~<~})
         * for case-sensitive prefix searches so B-tree prefix indexes remain usable in both custom
         * and generic prepared-statement plans regardless of database collation.
         */
        void matchPatternPrefixRange(QueryWrapper<?> query, String value, TextMatchMode mode, TextMatchMode legacyMode) {
            if (value == null || value.isBlank()) return;
            TextMatchMode effective = mode == null ? legacyMode : mode;
            if (effective != PREFIX || (ignoreCase && mode != null)) {
                match(query, value, mode, legacyMode);
                return;
            }
            String text = value.strip();
            if (!isValidUnicodeScalarString(text)) {
                match(query, value, mode, legacyMode);
                return;
            }
            String upper = nextPrefix(text);
            if ("N/A".equalsIgnoreCase(text)) {
                query.and(group -> group
                        .and(prefix -> applyPatternRange(prefix, column, text, upper))
                        .or().isNull(column)
                        .or().eq(column, ""));
            } else {
                applyPatternRange(query, column, text, upper);
            }
        }
    }

    private static void applyPatternRange(QueryWrapper<?> query, String column, String lower, String upper) {
        query.apply(column + " ~>=~ {0}", lower);
        if (upper != null) {
            query.apply(column + " ~<~ {0}", upper);
        }
    }

    static boolean isValidUnicodeScalarString(String text) {
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }

    /**
     * Computes the tightest exclusive upper bound for UTF-8 byte-order ({@code text_pattern_ops})
     * prefix matching. Returns {@code null} only when every code point is {@code U+10FFFF}, in
     * which case {@code column ~>=~ prefix} alone is exact.
     */
    static String nextPrefix(String prefix) {
        int index = prefix.length();
        while (index > 0) {
            int cp = prefix.codePointBefore(index);
            int cpStart = index - Character.charCount(cp);
            if (cp < Character.MAX_CODE_POINT) {
                int nextCp = (cp == 0xD7FF) ? 0xE000 : (cp + 1);
                return new StringBuilder(cpStart + 2)
                        .append(prefix, 0, cpStart)
                        .appendCodePoint(nextCp)
                        .toString();
            }
            index = cpStart;
        }
        return null;
    }

    static String escape(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    static void applyModules(QueryWrapper<?> q, java.util.List<String> names) {
        if (names == null) return;
        if (names.size() > 500 || names.stream().anyMatch(s -> s == null || s.isBlank() || s.length() > 512)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!names.isEmpty()) q.in("module_name", names.stream().map(String::strip).distinct().sorted().toList());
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
