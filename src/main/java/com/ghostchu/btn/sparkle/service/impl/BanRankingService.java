package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.*;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.mapper.BanHistoryMapper;
import com.ghostchu.btn.sparkle.service.PeerGeoIpHydrationService;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import com.google.common.util.concurrent.Striped;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.locks.Lock;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.CONTAINS;
import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.PREFIX;
import static com.ghostchu.btn.sparkle.service.impl.PeerRecordFilters.Text;

@Service
public class BanRankingService {
    private static final String PREFIX_KEY = RedisKeyConstant.BAN_RANKING.getKey();
    private static final Duration TTL = Duration.ofMinutes(15);
    private static final List<String> DEFAULTS = List.of(
            "com.ghostchu.peerbanhelper.module.impl.rule.ProgressCheatBlocker",
            "com.ghostchu.peerbanhelper.module.impl.rule.MultiDialingBlocker");
    private final Striped<Lock> locks = Striped.lock(128);
    private final IpTagService ipTags;
    private final BanHistoryMapper mapper;
    private final PeerGeoIpHydrationService hydration;
    private final RedisTemplate<String, String> redis;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final BtnRuntimeConfigService config;

    public BanRankingService(BanHistoryMapper mapper, PeerGeoIpHydrationService hydration,
                             @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                             ObjectMapper json, TransactionTemplate transaction, IpTagService ipTags,
                             BtnRuntimeConfigService config) {
        this.ipTags = ipTags;
        this.mapper = mapper;
        this.hydration = hydration;
        this.redis = redis;
        this.json = json;
        this.transaction = transaction;
        this.config = config;
    }

    static QueryWrapper<BanHistory> predicates(Filters f) {
        var q = new QueryWrapper<BanHistory>().isNotNull("peer_ip");
        var names = f == null || f.modules() == null ? DEFAULTS : f.modules();
        PeerRecordFilters.applyModules(q, names);
        if (f != null) {
            PeerRecordFilters.address(q, f.peerIp(), f.peerPort(), f.torrentId());
            GeoIpPredicates.apply(q, f.geoIp());
            Text.PEER_ID.match(q, f.peerId(), f.peerIdMatchMode(), PREFIX);
            Text.CLIENT_NAME.match(q, f.peerClientName(), f.peerClientNameMatchMode(), PREFIX);
            Text.RULE.match(q, f.rule(), CONTAINS, CONTAINS);
            Text.DESCRIPTION.match(q, f.description(), CONTAINS, CONTAINS);
        }
        return q;
    }

    // Hash the effective predicates, bound values, and aggregation prefixes before appending the rolling window.
    String key(QueryWrapper<BanHistory> q, int ipv4Prefix, int ipv6Prefix) {
        String sql = q.getSqlSegment();
        String input = encode(List.of(sql, new TreeMap<>(q.getParamNameValuePairs()), ipv4Prefix, ipv6Prefix));
        try {
            return PREFIX_KEY + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Page query(Query request) {
        int page = request.page() == null ? 1 : request.page();
        int size = request.size() == null ? 25 : request.size();
        boolean refresh = Boolean.TRUE.equals(request.refresh());
        if (page < 1 || size < 1 || size > 100 || (request.snapshot() != null &&
                (refresh || request.filters() != null))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (request.snapshot() != null) return page(snapshot(request.snapshot()), true, page, size);
        int ipv4Prefix = config.intValue("banRanking", "ipv4Prefix");
        int ipv6Prefix = config.intValue("banRanking", "ipv6Prefix");
        var filters = predicates(request.filters());
        String key = key(filters, ipv4Prefix, ipv6Prefix);
        Lock lock = locks.get(key);
        lock.lock();
        try {
            String id = refresh ? null : redis.opsForValue().get(key);
            if (id != null) {
                String data = redis.opsForValue().get(PREFIX_KEY + id);
                if (data != null) return page(decode(data, Snapshot.class), true, page, size);
            }
            var result = build(filters, ipv4Prefix, ipv6Prefix);
            redis.opsForValue().set(key, result.id().toString(), TTL);
            return page(result, false, page, size);
        } finally {
            lock.unlock();
        }
    }

    private Snapshot build(QueryWrapper<BanHistory> filters, int ipv4Prefix, int ipv6Prefix) {
        var end = OffsetDateTime.now(ZoneOffset.UTC);
        var start = end.minusHours(24);
        filters.ge("populate_time", start).lt("populate_time", end);
        var batch = new Batch();
        // PostgreSQL cursor fetches require an active transaction.
        transaction.executeWithoutResult(status -> mapper.rankNetworks(
                filters, ipv4Prefix, ipv6Prefix, ctx -> batch.accept(ctx.getResultObject())));
        batch.flush();
        var snapshot = new Snapshot(batch.id, start.toString(), end.toString(),
                batch.bans, batch.v4, batch.v6, ipv4Prefix, ipv6Prefix);
        String key = PREFIX_KEY + batch.id;
        redis.expire(key + ":rows", TTL.plusMinutes(2));
        redis.opsForValue().set(key + ":leaders", encode(batch.leaders), TTL.plusMinutes(2));
        redis.opsForValue().set(key, encode(snapshot), TTL);
        return snapshot;
    }

    private final class Batch {
        final UUID id = UUID.randomUUID();
        final List<String> pending = new ArrayList<>(500);
        final List<Row> leaders = new ArrayList<>();
        long bans;
        int v4;
        int v6;

        void accept(BanHistoryMapper.NetworkCount network) {
            var geo = network.geo() == null ? null :
                    hydration.hydrate(decode(network.geo(), StoredPeerGeoIp.class), network.sample());
            if (geo != null && geo.getAs() != null) geo.getAs().setIpAddress(null);
            var row = new Row(network.network(), network.version(), network.bans(), geo);
            bans += row.bans();
            if ((row.version() == 4 ? ++v4 : ++v6) <= 100) leaders.add(row);
            pending.add(encode(row));
            if (pending.size() == 500) flush();
        }

        void flush() {
            if (pending.isEmpty()) return;
            String key = PREFIX_KEY + id + ":rows";
            redis.opsForList().rightPushAll(key, pending);
            redis.expire(key, TTL.plusMinutes(2));
            pending.clear();
        }
    }

    public Snapshot snapshot(UUID id) {
        String value = redis.opsForValue().get(PREFIX_KEY + id);
        if (value == null) throw new ResponseStatusException(HttpStatus.GONE);
        return decode(value, Snapshot.class);
    }

    private Page page(Snapshot snapshot, boolean cached, int page, int size) {
        int total = snapshot.ipv4() + snapshot.ipv6();
        String leaders = redis.opsForValue().get(PREFIX_KEY + snapshot.id() + ":leaders");
        if (leaders == null) throw new ResponseStatusException(HttpStatus.GONE);
        var top = Arrays.asList(decode(leaders, Row[].class));
        var records = rows(snapshot, (page - 1L) * size, size);
        var tags = ipTags.lookupOverlapping(java.util.stream.Stream.concat(top.stream(), records.stream()).map(Row::network).toList());
        return new Page(snapshot, cached, top, records, tags, page, size, total, Math.ceilDiv(total, size));
    }

    public List<Row> rows(Snapshot snapshot, long offset, int size) {
        long remaining = snapshot.ipv4() + snapshot.ipv6() - offset;
        if (remaining <= 0) return List.of();
        var data = redis.opsForList().range(PREFIX_KEY + snapshot.id() + ":rows", offset, offset + size - 1);
        if (data == null || data.size() != Math.min(size, remaining)) throw new ResponseStatusException(HttpStatus.GONE);
        return data.stream().map(value -> decode(value, Row.class)).toList();
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private <T> T decode(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
