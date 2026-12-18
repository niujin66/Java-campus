package com.csu.loop.service;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.vo.CategoryTreeVO;
import com.csu.loop.vo.ItemSearchResultVO;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.PageResult;

import java.util.List;

/**
 * 「物品检索与筛选」模块业务服务（B27、B28、X03）。
 */
public interface ItemQueryService {

    /** B27 单件多条件检索；含批次余量、空态同分类补位与异步热搜词累加。 */
    ItemSearchResultVO search(ItemSearchQuery query);

    /** B28 is_show=1 的两级分类树。 */
    List<CategoryTreeVO> categories();

    /** X03 热门物品：优先读 hot:item:{campus}，Redis 异常或缓存不足时回源 MySQL。 */
    PageResult<ItemSummaryVO> hot(String campus, PageQuery pageQuery);
}
