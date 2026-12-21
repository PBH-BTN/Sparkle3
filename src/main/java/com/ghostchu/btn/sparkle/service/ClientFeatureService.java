package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rule;
import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rules;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.ClientFeatureMapper;
import com.ghostchu.btn.sparkle.util.PeerIdParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClientFeatureService {
    private final ClientFeatureMapper mapper;
    private final ObjectMapper json;
    private record Snapshot(int revision, PeerIdParser parser) {}
    private volatile Snapshot cached;

    public Rules read() {
        try {
            return json.readValue(mapper.snapshot(), Rules.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid client feature configuration", e);
        }
    }

    public PeerIdParser parser() {
        Snapshot current = cached;
        if (current == null || current.revision() != mapper.revision()) {
            Rules rules = read();
            current = new Snapshot(rules.revision(), new PeerIdParser(rules.rules()));
            cached = current;
        }
        return current.parser();
    }

    public Rules save(Rules input, long actor) throws BusinessException {
        validate(input);
        try {
            if (mapper.replace(input.revision(), json.writeValueAsString(input.rules())) != 1) {
                throw new BusinessException(HttpStatus.CONFLICT, "规则已变更，请刷新后重试");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        log.info("Client features updated by uid={} revision={} count={}", actor, input.revision() + 1, input.rules().size());
        return new Rules(input.revision() + 1, input.rules());
    }

    private static boolean valid(String value, int max) {
        return value != null && value.length() <= max && value.equals(value.strip())
                && value.chars().noneMatch(Character::isISOControl);
    }

    static void validate(Rules input) throws BusinessException {
        record Group(String client, int index) {}
        var modes = new HashMap<Group, Boolean>();
        var conditions = new HashMap<Group, Set<String>>();
        var singles = new HashSet<String>();
        var clients = new HashMap<String, Rule>();
        if (input.rules() == null || input.rules().size() > 1000) throw invalid();
        for (var rule : input.rules()) {
            if (rule == null || rule.mode() == null || !valid(rule.client(), 100) || rule.client().isEmpty()
                    || !valid(rule.requiredName(), 100) || !valid(rule.requiredPeer(), 20)
                    || !valid(rule.feature(), 100) || rule.feature().isEmpty()
                    || rule.priority() < -9999 || rule.priority() > 9999) throw invalid();
            String key = rule.feature();
            boolean supported = switch (rule.mode()) {
                case "AZ" -> key.matches("[a-zA-Z0-9]{2,3}");
                case "SHADOW", "MAINLINE" -> key.matches("[a-zA-Z]");
                case "SPECIAL" -> Set.of("BitSpirit", "BitLord", "BitComet", "Shareaza",
                        "I2PSnark", "Experimental", "Mainline").contains(key);
                case "PREFIX", "SIMPLE" -> key.length() <= 20;
                case "NAME" -> true;
                default -> false;
            };
            if (rule.mode().equals("NAME")) key = key.toLowerCase(Locale.ROOT);
            var group = new Group(rule.client(), rule.group());
            String feature = rule.mode() + ":" + key;
            if (!supported || rule.group() < 0 || rule.group() >= 1000
                    || modes.computeIfAbsent(group, ignored -> rule.matchAll()) != rule.matchAll()
                    || !conditions.computeIfAbsent(group, ignored -> new HashSet<>()).add(feature)
                    || (!rule.matchAll() && !singles.add(feature))) throw invalid();
            Rule prior = clients.put(rule.client(), rule);
            if (prior != null && (!prior.requiredName().equals(rule.requiredName())
                    || !prior.requiredPeer().equals(rule.requiredPeer())
                    || prior.priority() != rule.priority())) throw invalid();
        }
        var combinations = new HashSet<Set<String>>();
        for (var entry : conditions.entrySet()) {
            if (modes.get(entry.getKey()) && !combinations.add(entry.getValue())) throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(HttpStatus.BAD_REQUEST, "请检查识别特征是否有效、重复，以及同一客户端的必要共同特征是否一致");
    }
}
