package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.google.common.net.InetAddresses;
import com.google.common.util.concurrent.Striped;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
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
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private final IpTagMapper mapper;
    private final IpTagService tags;
    private final OkHttpClient client = new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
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

    private final Striped<Lock> sourceLocks = Striped.lock(256);

    @MonitoredScheduledTask(id = "ip-tag-refresh", group = TaskGroup.SYNC,
            nameKey = "admin.tasks.items.ip-tag-refresh.name",
            descriptionKey = "admin.tasks.items.ip-tag-refresh.description",
            scheduleType = TaskScheduleType.EVENT)
    public void refreshTag(long tagId) {
        var sources = mapper.sources(tagId);
        if (sources.isEmpty()) MonitoredTaskOutcome.skipped("No IP tag subscriptions");
        refreshSources(sources);
    }

    public void refresh() {
        long cursor = 0;
        while (true) {
            var sources = mapper.nextSources(cursor);
            if (sources.isEmpty()) break;
            refreshSources(sources);
            cursor = sources.getLast().id();
        }
        if (cursor == 0) MonitoredTaskOutcome.skipped("No IP tag subscriptions");
    }

    private void refreshSources(List<IpTagMapper.Source> sources) {
        int failed = 0;
        for (var source : sources) {
            var lock = sourceLocks.get(source.id());
            lock.lock();
            try {
                tags.replaceSource(source.id(), download(source.url()));
            } catch (IOException | RuntimeException ex) {
                failed++;
                log.warn("IP tag subscription {} refresh failed ({})", source.id(), ex.getClass().getSimpleName());
            } finally {
                lock.unlock();
            }
        }
        if (failed > 0) MonitoredTaskOutcome.failure("Failed IP tag subscriptions: " + failed);
    }

    List<String> download(String url) throws IOException {
        try (var response = client.newCall(new Request.Builder().url(normalize(url)).build()).execute()) {
            return read(response);
        }
    }

    static List<String> read(Response response) throws IOException {
        if (response.code() != 200) throw new IOException("Unexpected HTTP status");
        byte[] bytes = response.body().byteStream().readNBytes(MAX_BYTES + 1);
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Invalid subscription size");
        return new String(bytes, StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "").lines()
                .map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .limit(50_001).toList();
    }
}
