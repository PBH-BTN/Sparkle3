package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRuleModels.*;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.google.common.net.InetAddresses;
import inet.ipaddr.IPAddress;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
public class BanRuleService {
    private static final String DENY = "ip_denylist";
    private final IRuleService rules;
    private final RulePreviewService preview;

    public Coverage coverage(List<String> networks) {
        var selected = validate(networks);
        Map<String, List<Hit>> matches = new LinkedHashMap<>();
        var choices = new ArrayList<Choice>();
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        for (Rule rule : rules.list(new QueryWrapper<Rule>().eq("type", DENY).orderByAsc("category", "id"))) {
            choices.add(new Choice(rule.getId().toString(), rule.getCategory(), rule.getStartsAt(), rule.getEndsAt()));
            if (!rule.activeAt(now)) continue;
            addHits(selected, rule.getContent(), new Hit("manual", rule.getCategory()), matches);
        }
        for (var hit : rules.matchTagRules(List.copyOf(selected.networks))) {
            if (!"ip_tag".equals(hit.ruleType())) continue;
            matches.computeIfAbsent(hit.address(), ignored -> new ArrayList<>()).add(new Hit("manual", hit.name()));
        }
        for (var entry : preview.dynamicDenyEntries(true)) {
            addHits(selected, entry.content(), new Hit(entry.source(), null), matches);
        }
        return new Coverage(choices, matches);
    }

    private static void addHits(Selection selected, String content, Hit hit, Map<String, List<Hit>> matches) {
        for (String network : selected.coveredBy(content)) {
            matches.computeIfAbsent(network, ignored -> new ArrayList<>()).add(hit);
        }
    }

    @Transactional
    public Added create(NewRule input) {
        String name = input.category() == null ? "" : input.category().strip();
        if (name.isEmpty() || name.length() > 255 || name.lines().count() != 1 || name.indexOf(0) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        IRuleService.validateWindow(input.startsAt(), input.endsAt());
        var selected = validate(input.networks());
        Rule rule = new Rule().setType(DENY).setCategory(name)
                .setStartsAt(input.startsAt()).setEndsAt(input.endsAt()).setContent(String.join("\n", selected.networks));
        if (!rules.save(rule)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return new Added(rule.getId().toString(), selected.networks.size());
    }

    @Transactional
    public Added append(long id, List<String> networks) {
        var selected = validate(networks);
        var rule = rules.getOne(new QueryWrapper<Rule>().eq("id", id).eq("type", DENY).last("FOR UPDATE"));
        if (rule == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        String original = rule.getContent();
        selected.networks.removeAll(selected.coveredBy(original));
        if (!selected.networks.isEmpty()) {
            String separator = original.isEmpty() || original.endsWith("\n") ? "" : "\n";
            rule.setContent(original + separator + String.join("\n", selected.networks));
            if (!rules.updateById(rule)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return new Added(Long.toString(id), selected.networks.size());
    }

    private static Selection validate(List<String> networks) {
        if (networks == null || networks.isEmpty() || networks.size() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var selection = new Selection();
        for (String raw : networks) {
            if (raw == null || !raw.matches("[0-9A-Fa-f:.]{2,39}/[0-9]{1,3}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            int slash = raw.indexOf('/');
            String host = raw.substring(0, slash);
            String prefixText = raw.substring(slash + 1);
            if (prefixText.length() > 1 && prefixText.startsWith("0")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            int prefix = Integer.parseInt(prefixText);
            boolean ipv6 = host.contains(":");
            if (!InetAddresses.isInetAddress(host)
                    || (ipv6 ? (prefix < 32 || prefix > 128) : (prefix < 8 || prefix > 32))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            var range = IpRuleRange.parse(raw);
            var address = InetAddresses.forString(host);
            if (range == null || (address.getAddress().length == 16) != ipv6 ||
                    !new BigInteger(1, address.getAddress()).equals(range.lower())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            String canonical = InetAddresses.toAddrString(address) + "/" + prefix;
            selection.networks.add(canonical);
            selection.index.computeIfAbsent(range.version(), ignored -> new TreeMap<>())
                    .put(range.lower(), new Block(canonical, range.upper()));
        }
        return selection;
    }

    private record Block(String network, BigInteger upper) {}

    private static final class Selection {
        final Set<String> networks = new LinkedHashSet<>();
        final Map<IPAddress.IPVersion, TreeMap<BigInteger, Block>> index = new EnumMap<>(IPAddress.IPVersion.class);

        // Scan each rule once. A single banned host does not cover its parent subnet.
        Set<String> coveredBy(String content) {
            Set<String> covered = new HashSet<>();
            content.lines().forEach(line -> {
                var rule = IpRuleRange.parse(line);
                if (rule == null) return;
                var family = index.get(rule.version());
                if (family == null) return;
                family.subMap(rule.lower(), true, rule.upper(), true).values().forEach(block -> {
                    if (block.upper().compareTo(rule.upper()) <= 0) covered.add(block.network());
                });
            });
            return covered;
        }
    }
}
