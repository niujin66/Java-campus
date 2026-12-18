package com.csu.loop.service.impl;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.service.ItemQueryService;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.util.SortWhitelist;
import com.csu.loop.vo.CategoryTreeVO;
import com.csu.loop.vo.ItemSearchResultVO;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.PageResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * 「物品检索与筛选」模块业务实现（B27、B28、X03）。
 *
 * <p>过滤、分页、排序全部下推 SQL；Java 层只做参数归一化、关键字转义与空态补位。
 * Redis 读写一律走 {@link SafeRedisHelper}，不可用时两个读接口仍正常返回。
 */
@Service
public class ItemQueryServiceImpl implements ItemQueryService {

    private static final Logger log = LoggerFactory.getLogger(ItemQueryServiceImpl.class);

    private static final int RECOMMENDATION_LIMIT = 4;
    private static final long HOT_SEARCH_TTL_DAYS = 7L;
    private static final String EMPTY_TIP = "没有找到符合条件的物品，试试清除部分筛选条件后重试";
    private static final String EMPTY_TIP_WITH_RECOMMENDATIONS = "当前条件下暂无结果，已为你推荐同分类的在售物品";

    private final ItemMapper itemMapper;
    private final CategoryMapper categoryMapper;
    private final SafeRedisHelper safeRedis;
    private final Executor asyncExecutor;

    public ItemQueryServiceImpl(ItemMapper itemMapper,
                                CategoryMapper categoryMapper,
                                SafeRedisHelper safeRedis,
                                @Qualifier("asyncExecutor") Executor asyncExecutor) {
        this.itemMapper = itemMapper;
        this.categoryMapper = categoryMapper;
        this.safeRedis = safeRedis;
        this.asyncExecutor = asyncExecutor;
    }

    @Override
    public ItemSearchResultVO search(ItemSearchQuery query) {
        if (query == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少检索条件");
        }

        int page = query.getNormalizedPage();
        int pageSize = query.getNormalizedPageSize();
        // 先校验排序白名单：非法 sort 不进入任何数据库查询。
        String orderBySql = query.resolvedOrderBySql();
        normalizeFilters(query);

        String keyword = query.getKeyword();
        String keywordPattern = keyword == null ? null : escapeLike(keyword);

        List<Long> categoryIds = null;
        if (query.getCategoryId() != null) {
            List<Long> expanded = categoryMapper.selectSearchCategoryIds(query.getCategoryId());
            categoryIds = expanded == null ? Collections.emptyList() : expanded;
        }

        long total = itemMapper.countSearchDynamic(query, keywordPattern, categoryIds);
        int pages = pages(total, pageSize);

        List<ItemSummaryVO> list = Collections.emptyList();
        if (total > 0 && page <= pages) {
            long offset = (long) (page - 1) * pageSize;
            List<ItemSummaryVO> rows = itemMapper.searchDynamic(
                    query, keywordPattern, categoryIds, offset, pageSize, orderBySql);
            list = rows == null ? Collections.emptyList() : rows;
        }

        ItemSearchResultVO result = new ItemSearchResultVO(list, total, pages, page, pageSize);

        if (query.getBatchKey() != null) {
            result.setBatchRemaining(itemMapper.countBatchRemaining(query.getBatchKey()));
        }

        if (total == 0) {
            fillEmptyState(categoryIds, result);
        }

        if (keyword != null) {
            recordHotSearchAsync(keyword);
        }
        return result;
    }

    @Override
    public List<CategoryTreeVO> categories() {
        List<CategoryTreeVO> tree = categoryMapper.selectVisibleTree();
        return tree == null ? Collections.emptyList() : tree;
    }

    @Override
    public PageResult<ItemSummaryVO> hot(String campus, PageQuery pageQuery) {
        PageQuery paging = pageQuery == null ? new PageQuery() : pageQuery;
        int page = paging.getNormalizedPage();
        int pageSize = paging.getNormalizedPageSize();
        String campusFilter = trimToNull(campus);

        long total = itemMapper.countHot(campusFilter);
        int pages = pages(total, pageSize);
        if (total == 0 || page > pages) {
            return new PageResult<>(Collections.emptyList(), total, pages, page, pageSize);
        }

        long offset = (long) (page - 1) * pageSize;
        String orderBySql = SortWhitelist.resolveItemSort("hot");

        List<ItemSummaryVO> list = null;
        if (campusFilter != null) {
            Set<String> members = safeRedis.zRevRange(
                    RedisKey.hotItem(campusFilter), offset, offset + pageSize - 1L);
            List<Long> ids = parseItemIds(members);
            if (!ids.isEmpty()) {
                List<ItemSummaryVO> checked = itemMapper.selectOnSaleByIds(ids, campusFilter, orderBySql);
                long expected = Math.min(pageSize, total - offset);
                if (checked != null && checked.size() == expected) {
                    list = checked;
                }
            }
        }

        if (list == null) {
            List<ItemSummaryVO> rows = itemMapper.selectHotPage(
                    campusFilter, offset, pageSize, orderBySql);
            list = rows == null ? Collections.emptyList() : rows;
        }
        return new PageResult<>(list, total, pages, page, pageSize);
    }

    /** 空态：同分类最多补 4 件，无分类或没有补位时返回明确文案。 */
    private void fillEmptyState(List<Long> categoryIds, ItemSearchResultVO result) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            result.setEmptyTip(EMPTY_TIP);
            return;
        }
        List<ItemSummaryVO> recommendations = itemMapper.selectRecommendations(
                categoryIds, RECOMMENDATION_LIMIT, SortWhitelist.resolveItemSort("latest"));
        if (recommendations == null || recommendations.isEmpty()) {
            result.setEmptyTip(EMPTY_TIP);
            return;
        }
        result.setRecommendations(recommendations);
        result.setEmptyTip(EMPTY_TIP_WITH_RECOMMENDATIONS);
    }

    private void recordHotSearchAsync(String keyword) {
        try {
            asyncExecutor.execute(() -> {
                try {
                    safeRedis.zIncrByWithTtl(
                            RedisKey.hotSearch(), keyword, 1D, Duration.ofDays(HOT_SEARCH_TTL_DAYS));
                } catch (Exception ex) {
                    log.warn("热搜词异步累加失败: keyword={}, err={}", keyword, ex.getMessage());
                }
            });
        } catch (Exception ex) {
            // 线程池拒绝也不能影响已成功的检索响应。
            log.warn("热搜词异步任务提交失败: keyword={}, err={}", keyword, ex.getMessage());
        }
    }

    /** 关键字 trim + LIKE 通配符转义；反过来在 XML 中统一用 ESCAPE '\\' 还原成字面量。 */
    private static String escapeLike(String keyword) {
        StringBuilder escaped = new StringBuilder(keyword.length() + 8);
        for (int i = 0; i < keyword.length(); i++) {
            char ch = keyword.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') {
                escaped.append('\\');
            }
            escaped.append(ch);
        }
        return escaped.toString();
    }

    /** 只归一化筛选字段；categoryId / page / pageSize 由现有字段语义处理。 */
    private static void normalizeFilters(ItemSearchQuery query) {
        query.setCampus(trimToNull(query.getCampus()));
        query.setTradeMode(trimToNull(query.getTradeMode()));
        query.setListingKind(trimToNull(query.getListingKind()));
        query.setConditionLevel(trimToNull(query.getConditionLevel()));
        query.setBatchKey(trimToNull(query.getBatchKey()));
        query.setKeyword(trimToNull(query.getKeyword()));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int pages(long total, int pageSize) {
        if (total <= 0) {
            return 0;
        }
        long pages = (total + pageSize - 1L) / pageSize;
        return pages > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) pages;
    }

    /** Redis ZSet 成员是字符串，只接受正整数形态的物品 id；非法成员直接忽略并由回源保证完整分页。 */
    private static List<Long> parseItemIds(Set<String> members) {
        if (members == null || members.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = new ArrayList<>(members.size());
        for (String member : members) {
            if (member == null) {
                continue;
            }
            String text = member.trim();
            if (text.isEmpty()) {
                continue;
            }
            try {
                long id = Long.parseLong(text);
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // 缓存脏成员不参与 SQL 回查；本页将回源 MySQL。
            }
        }
        return ids;
    }
}
