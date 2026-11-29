package com.csu.loop.controller;

import com.csu.loop.util.Result;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * X01 健康检查接口（GET /api/health）
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ObjectProvider<DataSource> dataSourceProvider;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    public HealthController(ObjectProvider<DataSource> dataSourceProvider,
                            ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.dataSourceProvider = dataSourceProvider;
        this.redisTemplateProvider = redisTemplateProvider;
    }

    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("db", checkWithTimeout(this::checkDb));
        data.put("redis", checkWithTimeout(this::checkRedis));
        data.put("time", LocalDateTime.now().format(FMT));
        return Result.ok(data);
    }

    private String checkWithTimeout(java.util.function.Supplier<String> probe) {
        try {
            return CompletableFuture.supplyAsync(probe).get(1500, TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            return "DOWN";
        }
    }

    private String checkDb() {
        DataSource ds = dataSourceProvider.getIfAvailable();
        if (ds == null) {
            return "DOWN";
        }
        try (Connection conn = ds.getConnection()) {
            return conn.isValid(1) ? "UP" : "DOWN";
        } catch (Exception ex) {
            return "DOWN";
        }
    }

    private String checkRedis() {
        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        if (redis == null) {
            return "DOWN";
        }
        try {
            String pong = redis.execute((RedisCallback<String>) connection -> connection.ping());
            return "PONG".equalsIgnoreCase(pong) ? "UP" : "DOWN";
        } catch (Exception ex) {
            return "DOWN";
        }
    }
}
