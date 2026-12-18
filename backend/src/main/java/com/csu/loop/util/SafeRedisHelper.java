package com.csu.loop.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    /**
     * 带失败状态的读取结果。
     *
     * <p>推荐接口必须区分「Redis 正常返回但未命中」与「Redis 连接/超时」：
     * 前者应继续计算推荐，后者必须置 {@code degraded=true} 并回源 MySQL。
     * 普通读接口仍保持原返回契约，新增的推荐读接口使用本包装类型。
     */
    public static final class RedisRead<T> {

        private final T value;
        private final boolean unavailable;

        private RedisRead(T value, boolean unavailable) {
            this.value = value;
            this.unavailable = unavailable;
        }

        public static <T> RedisRead<T> ok(T value) {
            return new RedisRead<>(value, false);
        }

        public static <T> RedisRead<T> unavailable() {
            return new RedisRead<>(null, true);
        }

        public T getValue() {
            return value;
        }

        public boolean isUnavailable() {
            return unavailable;
        }
    }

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

    /**
     * 带失败状态的字符串读取；正常未命中返回 {@code ok(null)}，Redis 不可用返回
     * {@code unavailable()}。任何异常都不会向调用方抛出。
     */
    public RedisRead<String> getWithStatus(String key) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return RedisRead.unavailable();
        }
        try {
            return RedisRead.ok(redis.opsForValue().get(key));
        } catch (Exception ex) {
            log.warn("Redis get 失败已降级, key={}, err={}", key, ex.getMessage());
            return RedisRead.unavailable();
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

    /**
     * 写字符串缓存并设置 TTL；返回是否真正写入成功。
     * 推荐缓存写失败时调用方据此进入 MySQL 兜底并置 degraded。
     */
    public boolean setExWithStatus(String key, String value, long seconds) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return false;
        }
        try {
            redis.opsForValue().set(key, value, Duration.ofSeconds(seconds));
            return true;
        } catch (Exception ex) {
            log.warn("Redis setEx 失败已降级, key={}, err={}", key, ex.getMessage());
            return false;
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

    /** 带失败状态的 ZSet 倒序读取；正常空范围返回空列表，Redis 不可用单独标记。 */
    public RedisRead<List<String>> zRevRangeWithStatus(String key, long start, long end) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return RedisRead.unavailable();
        }
        try {
            Set<String> res = redis.opsForZSet().reverseRange(key, start, end);
            return RedisRead.ok(res == null ? Collections.emptyList() : new ArrayList<>(res));
        } catch (Exception ex) {
            log.warn("Redis zRevRange 失败已降级, key={}, err={}", key, ex.getMessage());
            return RedisRead.unavailable();
        }
    }

    /**
     * 带失败状态的 ZSet 倒序读取成员及 score，保持 Redis 返回的倒序。
     * 标签权重依赖 score，不能再用不带分数的 {@link #zRevRange} 近似。
     */
    public RedisRead<Map<String, Double>> zRevRangeWithScores(String key, long start, long end) {
        StringRedisTemplate redis = redis();
        if (redis == null) {
            return RedisRead.unavailable();
        }
        try {
            Set<ZSetOperations.TypedTuple<String>> tuples =
                    redis.opsForZSet().reverseRangeWithScores(key, start, end);
            Map<String, Double> result = new LinkedHashMap<>();
            if (tuples != null) {
                for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                    if (tuple == null || tuple.getValue() == null || tuple.getScore() == null) {
                        continue;
                    }
                    result.put(tuple.getValue(), tuple.getScore());
                }
            }
            return RedisRead.ok(result);
        } catch (Exception ex) {
            log.warn("Redis zRevRangeWithScores 失败已降级, key={}, err={}", key, ex.getMessage());
            return RedisRead.unavailable();
        }
    }
}
