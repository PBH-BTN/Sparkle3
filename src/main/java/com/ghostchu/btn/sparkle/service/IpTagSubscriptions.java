package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.google.common.net.InetAddresses;
import com.google.common.util.concurrent.Striped;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import inet.ipaddr.AddressStringException;
import inet.ipaddr.IPAddress;
import inet.ipaddr.IPAddressString;
import inet.ipaddr.IPAddressStringParameters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.locks.Lock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class IpTagSubscriptions {
    static final String MODULE = "ip-tag-subscriptions";
    private static final String ASN_SCHEME = "asn://";
    private static final String RIPESTAT_PREFIXES_URL = "https://stat.ripe.net/data/announced-prefixes/data.json?resource=";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final IPAddressStringParameters PARSE_PARAMS = new IPAddressStringParameters.Builder()
            .getIPv4AddressParametersBuilder()
            .allowLeadingZeros(true)
            .allowUnlimitedLeadingZeros(true)
            .allow_inet_aton(false)
            .getParentBuilder()
            .toParams();
    private final IpTagMapper mapper;
    private final IpTagService tags;
    private final OkHttpClient client = new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(Duration.ofSeconds(5))
            .readTimeout(Duration.ofSeconds(10))
            .callTimeout(Duration.ofSeconds(30))
            .dns(host -> {
                var addresses = Dns.SYSTEM.lookup(host);
                if (!addresses.stream().allMatch(IpTagSubscriptions::publicAddress)) {
                    throw new UnknownHostException("Non-public subscription host");
                }
                return addresses;
            }).build();

    private static boolean publicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isSiteLocalAddress()
                || address.isLinkLocalAddress() || address.isMulticastAddress()) return false;
        byte[] bytes = address.getAddress();
        int first = bytes[0] & 255;
        int second = bytes[1] & 255;
        if (bytes.length == 16) return (first & 0xe0) == 0x20 && !(first == 0x20 && second == 2);
        return first != 0 && first < 224 && !(first == 100 && second >= 64 && second <= 127)
                && !(first == 198 && (second == 18 || second == 19));
    }

    static String normalize(String input) {
        HttpUrl url = input == null ? null : HttpUrl.parse(input.strip());
        if (url == null || !input.strip().matches("(?i)https?://[^/\\\\\\s].*")
                || url.toString().length() > 2048 || !url.username().isEmpty()
                || !url.password().isEmpty() || url.fragment() != null
                || url.host().equals("localhost")
                || (InetAddresses.isInetAddress(url.host()) && !publicAddress(InetAddresses.forString(url.host())))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return url.toString();
    }

    static String normalizeAsn(String input) {
        String s = input == null ? "" : input.strip().toUpperCase(java.util.Locale.ROOT);
        if (s.startsWith("AS")) {
            s = s.substring(2).strip();
        }
        if (!s.matches("[1-9][0-9]{0,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        long number = Long.parseLong(s);
        if (number < 1 || number > 4_294_967_295L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ASN_SCHEME + "AS" + number;
    }

    static boolean isAsnSource(String url) {
        return url != null && url.startsWith(ASN_SCHEME);
    }

    static String displayHost(String url) {
        if (isAsnSource(url)) {
            return url.substring(ASN_SCHEME.length());
        }
        return HttpUrl.get(url).host();
    }

    private final Striped<Lock> sourceLocks = Striped.lock(256);

    @MonitoredScheduledTask(id = "ip-tag-refresh", group = TaskGroup.SYNC,
            nameKey = "admin.tasks.items.ip-tag-refresh.name",
            descriptionKey = "admin.tasks.items.ip-tag-refresh.description",
            scheduleType = TaskScheduleType.EVENT)
    public void refreshTag(long tagId) {
        var sources = mapper.sources(tagId);
        if (sources.isEmpty()) {
            MonitoredTaskOutcome.skipped("No IP tag subscriptions");
            return;
        }
        List<String> failures = new ArrayList<>();
        refreshSources(sources, failures);
        reportFailures(failures);
    }

    public void refresh() {
        long cursor = 0;
        List<String> failures = new ArrayList<>();
        while (true) {
            var sources = mapper.nextSources(cursor);
            if (sources.isEmpty()) break;
            refreshSources(sources, failures);
            cursor = sources.getLast().id();
        }
        if (cursor == 0) {
            MonitoredTaskOutcome.skipped("No IP tag subscriptions");
            return;
        }
        reportFailures(failures);
    }

    private void refreshSources(List<IpTagMapper.Source> sources, List<String> failures) {
        for (var source : sources) {
            var lock = sourceLocks.get(source.id());
            lock.lock();
            try {
                tags.replaceSource(source.id(), download(source.url()));
            } catch (IOException | RuntimeException ex) {
                String label = formatSourceLabel(source);
                String reason = formatFailureReason(ex);
                failures.add("- " + label + ": " + reason);
                log.warn("IP tag subscription {} [{}] refresh failed ({}: {})",
                        source.id(), label, ex.getClass().getSimpleName(), ex.getMessage());
            } finally {
                lock.unlock();
            }
        }
    }

    private static void reportFailures(List<String> failures) {
        if (failures.isEmpty()) return;
        MonitoredTaskOutcome.failure("Failed IP tag subscriptions (" + failures.size() + "):\n"
                + String.join("\n", failures));
    }

    private static String formatSourceLabel(IpTagMapper.Source source) {
        String tag = source.tagName() != null && !source.tagName().isBlank()
                ? source.tagName()
                : (source.tagId() > 0 ? "tag#" + source.tagId() : "subscription#" + source.id());
        String host = safeDisplayHost(source.url());
        return host == null ? tag : tag + " (" + host + ")";
    }

    private static String safeDisplayHost(String url) {
        if (url == null || url.isBlank()) return null;
        if (isAsnSource(url)) {
            return url.substring(ASN_SCHEME.length());
        }
        HttpUrl parsed = HttpUrl.parse(url);
        return parsed == null ? null : parsed.host();
    }

    private static String formatFailureReason(Exception ex) {
        String message;
        if (ex instanceof ResponseStatusException rse) {
            String reason = rse.getReason();
            message = (reason != null && !reason.isBlank()) ? reason : rse.getStatusCode().toString();
        } else {
            String raw = ex.getMessage();
            if (raw == null || raw.isBlank()) {
                message = ex.getClass().getSimpleName();
            } else if (ex.getClass() == IOException.class) {
                message = raw;
            } else {
                message = ex.getClass().getSimpleName() + ": " + raw;
            }
        }
        return message.replaceAll("\\s+", " ").strip();
    }

    List<String> download(String url) throws IOException {
        if (isAsnSource(url)) {
            String asn = url.substring(ASN_SCHEME.length());
            try (var response = client.newCall(new Request.Builder()
                    .url(RIPESTAT_PREFIXES_URL + asn)
                    .header("Accept", "application/json")
                    .build()).execute()) {
                return readAsnPrefixes(response);
            }
        }
        try (var response = client.newCall(new Request.Builder().url(normalize(url)).build()).execute()) {
            return read(response);
        }
    }

    static List<String> readAsnPrefixes(Response response) throws IOException {
        if (response.code() != 200) throw new IOException("Unexpected HTTP status: " + response.code());
        byte[] bytes = response.body().bytes();
        if (bytes.length == 0) throw new IOException("Empty ASN response");
        JsonNode root = JSON.readTree(bytes);
        JsonNode prefixes = root.path("data").path("prefixes");
        if (!prefixes.isArray()) {
            throw new IOException("Invalid ASN response payload");
        }
        List<String> result = new ArrayList<>();
        for (JsonNode item : prefixes) {
            String prefix = item.path("prefix").asText("").strip();
            if (prefix.isEmpty()) continue;
            IPAddress parsed = parseIpAddress(prefix);
            if (parsed != null) {
                result.add(parsed.toCanonicalString());
            }
        }
        return result;
    }

    static List<String> read(Response response) throws IOException {
        if (response.code() != 200) throw new IOException("Unexpected HTTP status: " + response.code());
        byte[] bytes = response.body().bytes();
        if (bytes.length == 0) throw new IOException("Empty subscription");
        List<String> result = new ArrayList<>();
        for (String rawLine : new String(bytes, StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "").lines().toList()) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            try {
                result.addAll(parseRuleLine(line));
            } catch (RuntimeException ex) {
                log.debug("Unable to parse IP tag subscription rule line: {}", line, ex);
            }
        }
        return result;
    }

    static List<String> parseRuleLine(String ele) {
        // 1. ipfilter.dat / eMule format:
        //    016.000.000.000 , 016.255.255.255 , 200 , Yet another organization
        //    016.000.000.000 - 016.255.255.255 , 000 , Yet another organization
        if (ele.contains(",")) {
            String[] splitted = ele.split(",");
            if (splitted.length >= 2 && splitted[0].contains("-")) {
                Integer level = parseIntOrNull(splitted[1]);
                if (level != null) {
                    if (level >= 128) return List.of();
                    return parseRange(splitted[0]);
                }
            }
            if (splitted.length >= 3) {
                Integer level = parseIntOrNull(splitted[2]);
                if (level != null) {
                    if (level >= 128) return List.of();
                    return spanRange(parseIpAddress(splitted[0]), parseIpAddress(splitted[1]));
                }
            }
        }

        // 2. PeerGuardian P2P (Description:start-end) or plain start-end range (IPv4 & IPv6)
        if (ele.contains("-")) {
            List<String> range = parseRange(ele);
            if (!range.isEmpty()) {
                return range;
            }
        }

        // 3. Single IP / CIDR (with optional inline # or // comment)
        String content = stripInlineComment(ele);
        if (content.isEmpty()) return List.of();

        IPAddress single = parseIpAddress(content);
        if (single != null) {
            return List.of(single.toCanonicalString());
        }
        if (content.contains("-")) {
            List<String> range = parseRange(content);
            if (!range.isEmpty()) {
                return range;
            }
        }
        return List.of(content);
    }

    private static String stripInlineComment(String ele) {
        int doubleSlashIndex = ele.indexOf("//");
        int hashIndex = ele.indexOf('#');
        int commentIndex = -1;
        if (doubleSlashIndex != -1 && hashIndex != -1) {
            commentIndex = Math.min(doubleSlashIndex, hashIndex);
        } else if (doubleSlashIndex != -1) {
            commentIndex = doubleSlashIndex;
        } else if (hashIndex != -1) {
            commentIndex = hashIndex;
        }
        return (commentIndex != -1 ? ele.substring(0, commentIndex) : ele).strip();
    }

    private static List<String> parseRange(String line) {
        int dashIndex = line.lastIndexOf('-');
        if (dashIndex <= 0 || dashIndex >= line.length() - 1) return List.of();

        IPAddress end = parseIpAddress(line.substring(dashIndex + 1));
        if (end == null || end.isMultiple()) return List.of();

        String left = line.substring(0, dashIndex).strip();
        IPAddress start = parseIpAddress(left);
        if (start == null || start.isMultiple() || start.isIPv4() != end.isIPv4()) {
            start = null;
            int colon = left.indexOf(':');
            while (colon >= 0) {
                IPAddress candidate = parseIpAddress(left.substring(colon + 1));
                if (candidate != null && !candidate.isMultiple() && candidate.isIPv4() == end.isIPv4()) {
                    start = candidate;
                    break;
                }
                colon = left.indexOf(':', colon + 1);
            }
        }
        return spanRange(start, end);
    }

    private static List<String> spanRange(IPAddress start, IPAddress end) {
        if (start == null || end == null || start.isMultiple() || end.isMultiple()) return List.of();
        if (start.isIPv4() != end.isIPv4() || start.compareTo(end) > 0) return List.of();
        IPAddress[] blocks = start.spanWithRange(end).spanWithPrefixBlocks();
        return Arrays.stream(blocks).map(IPAddress::toCanonicalString).toList();
    }

    private static IPAddress parseIpAddress(String raw) {
        if (raw == null) return null;
        String ip = raw.strip();
        if (ip.isEmpty()) return null;
        if (ip.startsWith("[") && ip.endsWith("]")) {
            ip = ip.substring(1, ip.length() - 1).strip();
        }
        try {
            IPAddress address = new IPAddressString(ip, PARSE_PARAMS).toAddress();
            if (address == null) return null;
            if (address.isIPv4Convertible()) {
                address = address.toIPv4();
            }
            return address;
        } catch (AddressStringException | RuntimeException ex) {
            return null;
        }
    }

    private static Integer parseIntOrNull(String raw) {
        if (raw == null) return null;
        String s = raw.strip();
        if (s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
