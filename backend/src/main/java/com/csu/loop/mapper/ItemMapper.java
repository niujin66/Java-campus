package com.csu.loop.mapper;

import com.csu.loop.dto.ItemSearchQuery;
import com.csu.loop.entity.Item;
import com.csu.loop.vo.ItemSummaryVO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 item 基础 Mapper
 */
public interface ItemMapper {

    Item selectById(@Param("id") Long id);

    int insert(Item record);

    int updateById(Item record);

    /**
     * 物品动态检索（B27 GET /api/item/search）。
     *
     * <p>{@code orderBySql} 是全工程唯一允许以 {@code ${}} 注入 XML 的参数，
     * 调用方必须传入 {@link ItemSearchQuery#resolvedOrderBySql()} 的结果，
     * 即经 {@link com.csu.loop.util.SortWhitelist} 白名单校验后的固定片段。
     *
     * @param q          筛选条件，可为空值字段
     * @param orderBySql 白名单排序片段（已自带 i.id 二级排序键）
     */
    List<ItemSummaryVO> searchDynamic(@Param("q") ItemSearchQuery q,
                                      @Param("orderBySql") String orderBySql);
}
