package com.settleflow.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Redis Cache-Aside wrapper for group balance summaries and simplified debt graphs.
 * Fails open (logs warning & returns cache miss) if Redis is temporarily unreachable,
 * so core read flows never go down because of a cache outage.
 */
@Service
public class GroupCacheService {
    private static final Logger log = LoggerFactory.getLogger(GroupCacheService.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    public GroupCacheService(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${app.cache.group-ttl-seconds:300}") long ttlSeconds) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public String debtsKey(UUID groupId) {
        return "settleflow:group:" + groupId + ":debts";
    }

    public <T> Optional<T> get(String key, Class<T> type) {
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(raw, type));
        } catch (Exception ex) {
            log.debug("Redis GET failed for key {}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    public void put(String key, Object value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (Exception ex) {
            log.debug("Redis SET failed for key {}: {}", key, ex.getMessage());
        }
    }

    public void evictGroup(UUID groupId) {
        try {
            redisTemplate.delete(debtsKey(groupId));
            log.debug("Evicted Redis cache for group {}", groupId);
        } catch (Exception ex) {
            log.debug("Redis DEL failed for group {}: {}", groupId, ex.getMessage());
        }
    }
}
