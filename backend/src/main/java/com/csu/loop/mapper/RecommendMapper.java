package com.csu.loop.mapper;

import com.csu.loop.vo.ItemSummaryVO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 智能标签推荐专用查询。
 *
 * <p>与通用物品检索 Mapper 分离，避免为推荐召回往 {@code ItemMapper} 追加模块私有 SQL。
 * 所有参数均使用 {@code #{}} 绑定；排序为固定字段，不接受前端动态 SQL。
 */
public interface RecommendMapper {

    /**
     * 按单个归一化标签召回同校区在售物品。
     *
     * <p>标签命中口径：分类名等于标签，或标题包含标签（均按小写/trim 后比较）。
     * 每个标签最多召回 limit 条，由 Service 汇总多个标签后统一加权排序。
     *
     * @param campus     请求校区（与 item.campus 同口径）
     * @param tag        归一化后的标签
     * @param tagPattern 已转义 LIKE 通配符的标签
     * @param limit      单标签召回上限
     */
    List<ItemSummaryVO> selectByTag(@Param("campus") String campus,
                                    @Param("tag") String tag,
                                    @Param("tagPattern") String tagPattern,
                                    @Param("limit") int limit);
}
