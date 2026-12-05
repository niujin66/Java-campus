package com.csu.loop.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Redis 安全降级封装：所有非强依赖缓存读写在异常时仅记 warn 日志，不阻断主交易链路
 */
@Component
public class SafeRedisHelper {

    private static final Logger log = LoggerFactory.getLogger(SafeRedisHelper.class);

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    public SafeRedisHelper(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisProvider = redisProvider;
    }

    public String get(String key) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (Exception ex) {
            log.warn("Redis get failed, key={}, err={}", key, ex.getMessage());
            return null;
        }
    }

    public void setEx(String key, String value, long seconds) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, value, Duration.ofSeconds(seconds));
        } catch (Exception ex) {
            log.warn("Redis setEx failed, key={}, err={}", key, ex.getMessage());
        }
    }

    public void delete(String key) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        try {
            redis.delete(key);
        } catch (Exception ex) {
            log.warn("Redis delete failed, key={}, err={}", key, ex.getMessage());
        }
    }

    /** A null result lets callers distinguish Redis unavailability from a script rejection. */
    public Long eval(RedisScript<Long> script, List<String> keys, String... arguments) {
        try {
            StringRedisTemplate redis = redisProvider.getIfAvailable();
            return redis == null ? null : redis.execute(script, keys, (Object[]) arguments);
        } catch (Exception ex) {
            log.warn("Redis script failed: {}", ex.getClass().getSimpleName());
            return null;
        }
    }

    public void zIncrByWithTtl(String key, String member, double delta, Duration ttl) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        try {
            redis.opsForZSet().incrementScore(key, member, delta);
            redis.expire(key, ttl);
        } catch (Exception ex) {
            log.warn("Redis zIncrBy failed, key={}, err={}", key, ex.getMessage());
        }
    }

    public Set<String> zRevRange(String key, long start, long end) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return Collections.emptySet();
        }
        try {
            Set<String> res = redis.opsForZSet().reverseRange(key, start, end);
            return res == null ? Collections.emptySet() : res;
        } catch (Exception ex) {
            log.warn("Redis zRevRange failed, key={}, err={}", key, ex.getMessage());
            return Collections.emptySet();
        }
    }
}
