package com.csu.loop;

import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.RecommendMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 页面 02/04 首页推荐接口（B26）测试：三级降级、缓存回库复核、
 * 跨校区缓存隔离、标签召回与 Redis 故障兜底。
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class RecommendApiTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ItemMapper items;

    @MockitoBean
    private RecommendMapper recommendMapper;

    @MockitoBean
    private SafeRedisHelper safeRedis;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @Test
    void anonymousHotRecommendationIsNotMarkedDegraded() throws Exception {
        given(safeRedis.zRevRangeWithStatus(eq(RedisKey.hotItem("新校区")), eq(0L), eq(23L)))
                .willReturn(SafeRedisHelper.RedisRead.ok(List.of("7", "8")));
        given(items.selectOnSaleByIds(eq(List.of(7L, 8L)), eq("新校区"), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(7), item(8)));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.degraded").value(false))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].reason").value("本校区热门"));
    }

    @Test
    void redisUnavailableFallsBackToDatabaseWithDegradedFlag() throws Exception {
        given(safeRedis.zRevRangeWithStatus(anyString(), anyLong(), anyLong()))
                .willReturn(SafeRedisHelper.RedisRead.unavailable());
        given(items.selectHotPage(eq("新校区"), eq(0L), eq(12), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(7)));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.degraded").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].reason").value("本校区热门"));
    }

    @Test
    void databaseFallbackFailureReturnsEmptyInsteadOf500() throws Exception {
        given(safeRedis.zRevRangeWithStatus(anyString(), anyLong(), anyLong()))
                .willReturn(SafeRedisHelper.RedisRead.unavailable());
        given(items.selectHotPage(any(), anyLong(), anyInt(), anyString()))
                .willThrow(new IllegalStateException("db down"));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.degraded").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void emptyHotFallsBackToDatabase() throws Exception {
        given(safeRedis.zRevRangeWithStatus(anyString(), anyLong(), anyLong()))
                .willReturn(SafeRedisHelper.RedisRead.ok(List.of()));
        given(items.selectHotPage(eq("新校区"), eq(0L), eq(12), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(7)));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.degraded").value(true))
                .andExpect(jsonPath("$.data.items[0].id").value(7));
    }

    @Test
    void userCacheIsRecheckedInOneBatchAndReturnedNotDegraded() throws Exception {
        long now = System.currentTimeMillis();
        String cache = "{\"campus\":\"新校区\",\"cachedAt\":" + now + ",\"items\":["
                + "{\"itemId\":7,\"reason\":\"因为你关注 台灯\"},"
                + "{\"itemId\":8,\"reason\":\"因为你关注 台灯\"},"
                + "{\"itemId\":9,\"reason\":\"因为你关注 教材\"},"
                + "{\"itemId\":10,\"reason\":\"因为你关注 台灯\"}]}";
        given(safeRedis.getWithStatus(RedisKey.recUser(5L)))
                .willReturn(SafeRedisHelper.RedisRead.ok(cache));
        given(items.selectOnSaleByIds(any(), eq("新校区"), anyString()))
                .willReturn(List.of(item(7), item(8), item(9), item(10)));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区").session(session(5L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.degraded").value(false))
                .andExpect(jsonPath("$.data.items.length()").value(4))
                .andExpect(jsonPath("$.data.items[0].id").value(7))
                .andExpect(jsonPath("$.data.items[0].reason").value("因为你关注 台灯"));

        verify(items, times(1)).selectOnSaleByIds(any(), eq("新校区"), anyString());
        verify(safeRedis, never()).zRevRangeWithStatus(anyString(), anyLong(), anyLong());
    }

    @Test
    void cacheFromAnotherCampusIsIgnoredAndTagsDriveRecall() throws Exception {
        long now = System.currentTimeMillis();
        String cache = "{\"campus\":\"本部\",\"cachedAt\":" + now + ",\"items\":["
                + "{\"itemId\":7,\"reason\":\"因为你关注 台灯\"}]}";
        given(safeRedis.getWithStatus(RedisKey.recUser(5L)))
                .willReturn(SafeRedisHelper.RedisRead.ok(cache));
        Map<String, Double> tags = new LinkedHashMap<>();
        tags.put("台灯", 5.0);
        tags.put("教材", 3.0);
        given(safeRedis.zRevRangeWithScores(RedisKey.tagUser(5L), 0, 4))
                .willReturn(SafeRedisHelper.RedisRead.ok(tags));
        given(recommendMapper.selectByTag("新校区", "台灯", "台灯", 50))
                .willReturn(List.of(item(7), item(8)));
        given(recommendMapper.selectByTag("新校区", "教材", "教材", 50))
                .willReturn(List.of(item(9)));
        given(safeRedis.setExWithStatus(eq(RedisKey.recUser(5L)), anyString(), anyLong()))
                .willReturn(true);

        mvc.perform(get("/api/item/recommend").param("campus", "新校区").session(session(5L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.degraded").value(false))
                .andExpect(jsonPath("$.data.items.length()").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(8))
                .andExpect(jsonPath("$.data.items[0].reason").value("因为你关注 台灯"))
                .andExpect(jsonPath("$.data.items[2].id").value(9))
                .andExpect(jsonPath("$.data.items[2].reason").value("因为你关注 教材"));

        verify(items, never()).selectOnSaleByIds(any(), anyString(), anyString());
    }

    @Test
    void tagCacheWriteFailureFallsBackToDatabase() throws Exception {
        given(safeRedis.getWithStatus(RedisKey.recUser(5L)))
                .willReturn(SafeRedisHelper.RedisRead.<String>ok(null));
        Map<String, Double> tags = new LinkedHashMap<>();
        tags.put("台灯", 5.0);
        given(safeRedis.zRevRangeWithScores(RedisKey.tagUser(5L), 0, 4))
                .willReturn(SafeRedisHelper.RedisRead.ok(tags));
        given(recommendMapper.selectByTag("新校区", "台灯", "台灯", 50))
                .willReturn(List.of(item(7)));
        given(safeRedis.setExWithStatus(eq(RedisKey.recUser(5L)), anyString(), anyLong()))
                .willReturn(false);
        given(items.selectHotPage(eq("新校区"), eq(0L), eq(12), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(8)));

        mvc.perform(get("/api/item/recommend").param("campus", "新校区").session(session(5L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.degraded").value(true))
                .andExpect(jsonPath("$.data.items[0].id").value(8));
    }

    @Test
    void missingCampusReturnsParamError() throws Exception {
        mvc.perform(get("/api/item/recommend"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(items, recommendMapper);
    }

    private static ItemSummaryVO item(long id) {
        ItemSummaryVO vo = new ItemSummaryVO();
        vo.setId(id);
        vo.setTitle("测试物品" + id);
        vo.setCategoryId(1L);
        vo.setTradeMode("exchange");
        vo.setCampus("新校区");
        vo.setStatus(1);
        vo.setViewCount(10);
        vo.setOwnerCredit(96);
        vo.setCreateTime(LocalDateTime.of(2026, 12, 18, 10, 0));
        return vo;
    }

    private static MockHttpSession session(long userId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER,
                new SessionUser(userId, "student01", "瑞同学", "student", "新校区", 1, 1));
        return session;
    }
}
