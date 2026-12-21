package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.IpTag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class IpTagCache {
    private final RedisTemplate<String, String> redis;
    private final ObjectMapper json = new ObjectMapper();

    public IpTagCache(@Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis) {
        this.redis = redis;
    }

    private String key(String address) {
        return RedisKeyConstant.IP_TAGS.getKey() + address;
    }

    Map<String, List<IpTag>> read(List<String> addresses) {
        var hits = new HashMap<String, List<IpTag>>();
        try {
            var values = redis.opsForValue().multiGet(addresses.stream().map(this::key).toList());
            if (values != null) {
                for (int i = 0; i < values.size(); i++) {
                    if (values.get(i) != null) {
                        hits.put(addresses.get(i), List.of(json.readValue(values.get(i), IpTag[].class)));
                    }
                }
            }
        } catch (RuntimeException ex) {
            log.warn("IP tag cache read failed ({})", ex.getClass().getSimpleName());
        }
        return hits;
    }

    void write(List<String> addresses, Map<String, List<IpTag>> results) {
        try {
            redis.executePipelined((RedisCallback<Object>) connection -> {
                for (String address : addresses) {
                    connection.stringCommands().setEx(key(address).getBytes(StandardCharsets.UTF_8), 300,
                            json.writeValueAsBytes(results.getOrDefault(address, List.of())));
                }
                return null;
            });
        } catch (RuntimeException ex) {
            log.warn("IP tag cache write failed ({})", ex.getClass().getSimpleName());
        }
    }
}
