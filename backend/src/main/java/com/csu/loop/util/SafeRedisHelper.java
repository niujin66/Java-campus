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
 * Redis 安全降级封装（对齐 DDD V1.5 第三章（六））。
 *
 * <p>契约：<b>任何</b>公开方法在 Redis 不可用（连接被拒、超时、模板缺失、甚至 provider 取用失败）时
 * 都不得向外抛出异常，只记 warn 日志并按方法语义返回安全默认值
 * （读返回 {@code null} / 空集合，写与删除静默失败），从而不阻断主交易链路。
 *
 * <p>写操作一律强制附加 TTL，避免降级期间产生永不过期的脏键。
 */
@Component
public class SafeRedisHelper {

    private static final Logger log = LoggerFactory.getLogger(SafeRedisHelper.class);

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    public SafeRedisHelper(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisProvider = redisProvider;
    }

    /**
     * 取用 Redis 模板；模板缺失或容器取用本身抛异常时一律降级为 {@code null}。
     */
    private StringRedisTemplate redis() {
        try {
            return redisProvider == null ? null : redisProvider.getIfAvailable();
        } catch (Exception ex) {
            log.warn("Redis 模板不可用，本次调用降级为无缓存: {}", ex.getMessage());
            return null;
        }
    }

    /** 读字符串缓存；任何异常返回 {@code null}，调用方须自行回源数据库。 */
    public String get(String key) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (Exception ex) {
            log.warn("Redis get 失败已降级, key={}, err={}", key, ex.getMessage());
            return null;
        }
    }

    /** 写字符串缓存并强制设置 TTL（单位秒）。 */
    public void setEx(String key, String value, long seconds) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, value, Duration.ofSeconds(seconds));
        } catch (Exception ex) {
            log.warn("Redis setEx 失败已降级, key={}, err={}", key, ex.getMessage());
        }
    }

    /** 读取并删除（验证码「校验即删」语义）；异常返回 {@code null}。 */
    public String getAndDelete(String key) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().getAndDelete(key);
        } catch (Exception ex) {
            log.warn("Redis getAndDelete 失败已降级, key={}, err={}", key, ex.getMessage());
            return null;
        }
    }

    /** 删除键；失败静默降级。 */
    public void delete(String key) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return;
        }
        try {
            redis.delete(key);
        } catch (Exception ex) {
            log.warn("Redis delete 失败已降级, key={}, err={}", key, ex.getMessage());
        }
    }

    /**
     * 执行 Lua 脚本（发码限流等原子操作）。
     * A null result lets callers distinguish Redis unavailability from a script rejection.
     */
    public Long eval(RedisScript<Long> script, List<String> keys, String... arguments) {
        try {
            StringRedisTemplate redis = redis();
            return redis == null ? null : redis.execute(script, keys, (Object[]) arguments);
        } catch (Exception ex) {
            log.warn("Redis script failed: {}", ex.getClass().getSimpleName());
            return null;
        }
    }

    /** ZSet 累加权重并刷新 TTL（标签权重、校区热门、热搜词）。 */
    public void zIncrByWithTtl(String key, String member, double delta, Duration ttl) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return;
        }
        try {
            redis.opsForZSet().incrementScore(key, member, delta);
            redis.expire(key, ttl);
        } catch (Exception ex) {
            log.warn("Redis zIncrBy 失败已降级, key={}, err={}", key, ex.getMessage());
        }
    }

    /** ZSet 倒序取成员；异常返回空集合。 */
    public Set<String> zRevRange(String key, long start, long end) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return Collections.emptySet();
        }
        try {
            Set<String> res = redis.opsForZSet().reverseRange(key, start, end);
            return res == null ? Collections.emptySet() : res;
        } catch (Exception ex) {
            log.warn("Redis zRevRange 失败已降级, key={}, err={}", key, ex.getMessage());
            return Collections.emptySet();
        }
    }
}
