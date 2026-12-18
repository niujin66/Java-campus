package com.csu.loop;

import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.vo.CategoryTreeVO;
import com.csu.loop.vo.ItemSummaryVO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 页面 02/03/04 检索相关接口（B27、B28、X03）测试：排序白名单、LIKE 转义、
 * 空态补位、分类树与热门缓存回源。
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class ItemQueryApiTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ItemMapper items;

    @MockitoBean
    private CategoryMapper categories;

    @MockitoBean
    private SafeRedisHelper safeRedis;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @Test
    void searchPushesWhitelistedSortAndStablePagination() throws Exception {
        given(items.countSearchDynamic(any(), any(), any())).willReturn(25L);
        given(items.searchDynamic(any(), any(), any(), anyLong(), anyInt(), anyString()))
                .willReturn(List.of(item(7), item(8)));

        mvc.perform(get("/api/item/search")
                        .param("keyword", "台灯")
                        .param("sort", "latest")
                        .param("page", "2")
                        .param("pageSize", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(25))
                .andExpect(jsonPath("$.data.pages").value(3))
                .andExpect(jsonPath("$.data.page").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(12))
                .andExpect(jsonPath("$.data.list.length()").value(2));

        verify(items).searchDynamic(any(), any(), any(), eq(12L), eq(12), eq("i.create_time DESC, i.id DESC"));
    }

    @Test
    void searchRejectsIllegalSortWithoutTouchingDatabase() throws Exception {
        mvc.perform(get("/api/item/search").param("sort", "id;drop table item"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(items, categories);
    }

    @Test
    void searchEscapesLikeAndExpandsCategoryForEmptyState() throws Exception {
        given(categories.selectSearchCategoryIds(2L)).willReturn(List.of(2L, 201L, 202L));
        given(items.countSearchDynamic(any(), any(), any())).willReturn(0L);
        given(items.selectRecommendations(any(), eq(4), anyString())).willReturn(List.of(item(99)));

        mvc.perform(get("/api/item/search")
                        .param("categoryId", "2")
                        .param("keyword", "100%_test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.emptyTip").value(containsString("同分类")))
                .andExpect(jsonPath("$.data.recommendations.length()").value(1));

        ArgumentCaptor<String> keywordPattern = ArgumentCaptor.forClass(String.class);
        verify(items).countSearchDynamic(any(), keywordPattern.capture(), any());
        assertThat(keywordPattern.getValue()).isEqualTo("100\\%\\_test");
        verify(categories).selectSearchCategoryIds(2L);
    }

    @Test
    void searchEmptyWithoutCategoryReturnsTipAndDoesNotRecommend() throws Exception {
        given(items.countSearchDynamic(any(), any(), any())).willReturn(0L);

        mvc.perform(get("/api/item/search"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.emptyTip").value(containsString("没有找到")))
                .andExpect(jsonPath("$.data.recommendations.length()").value(0));

        verify(items, never()).selectRecommendations(any(), anyInt(), anyString());
    }

    @Test
    void categoriesReturnVisibleTwoLevelTree() throws Exception {
        CategoryTreeVO root = new CategoryTreeVO(1L, "数码电子");
        root.setChildren(List.of(new CategoryTreeVO(101L, "平板与笔记本")));
        given(categories.selectVisibleTree()).willReturn(List.of(root));

        mvc.perform(get("/api/item/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].name").value("数码电子"))
                .andExpect(jsonPath("$.data[0].children[0].id").value(101));
    }

    @Test
    void hotUsesRedisIdsOnlyWhenRecheckFindsFullPage() throws Exception {
        given(items.countHot("新校区")).willReturn(1L);
        given(safeRedis.zRevRange(eq(RedisKey.hotItem("新校区")), eq(0L), eq(11L)))
                .willReturn(Set.of("7"));
        given(items.selectOnSaleByIds(eq(List.of(7L)), eq("新校区"), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(7)));

        mvc.perform(get("/api/item/hot").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list.length()").value(1));

        verify(items).selectOnSaleByIds(eq(List.of(7L)), eq("新校区"), eq("i.view_count DESC, i.id DESC"));
        verify(items, never()).selectHotPage(any(), anyLong(), anyInt(), anyString());
    }

    @Test
    void hotFallsBackToDatabaseWhenRedisUnavailableOrIncomplete() throws Exception {
        given(items.countHot("新校区")).willReturn(1L);
        given(safeRedis.zRevRange(anyString(), anyLong(), anyLong())).willReturn(Collections.<String>emptySet());
        given(items.selectHotPage(eq("新校区"), eq(0L), eq(12), eq("i.view_count DESC, i.id DESC")))
                .willReturn(List.of(item(7)));

        mvc.perform(get("/api/item/hot").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list.length()").value(1));

        verify(items).selectHotPage(eq("新校区"), eq(0L), eq(12), eq("i.view_count DESC, i.id DESC"));
    }

    @Test
    void hotFallsBackWhenCachedIdNoLongerOnSale() throws Exception {
        given(items.countHot("新校区")).willReturn(1L);
        given(safeRedis.zRevRange(anyString(), anyLong(), anyLong())).willReturn(Set.of("7"));
        given(items.selectOnSaleByIds(any(), eq("新校区"), anyString())).willReturn(List.of());
        given(items.selectHotPage(any(), anyLong(), anyInt(), anyString())).willReturn(List.of(item(8)));

        mvc.perform(get("/api/item/hot").param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].id").value(8));

        verify(items).selectOnSaleByIds(any(), eq("新校区"), anyString());
        verify(items).selectHotPage(any(), anyLong(), anyInt(), anyString());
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
}
