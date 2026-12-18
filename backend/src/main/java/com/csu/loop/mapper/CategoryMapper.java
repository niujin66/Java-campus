package com.csu.loop.mapper;

import com.csu.loop.entity.Category;
import com.csu.loop.vo.CategoryTreeVO;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 数据表 category 基础 Mapper
 */
public interface CategoryMapper {

    Category selectById(@Param("id") Long id);

    int insert(Category record);

    int updateById(Category record);

    /**
     * 取 is_show=1 的有效分类，用于 B03/B04 校验 categoryId 是否可发布。
     * 隐藏分类返回 {@code null}。
     */
    Category selectVisibleById(@Param("id") Long id);

    /**
     * 批量取有效分类，用于 B06 列表回填分类名。
     * 调用方必须保证 {@code ids} 非空。
     */
    List<Category> selectVisibleByIds(@Param("ids") Collection<Long> ids);

    /**
     * B27 分类筛选：返回分类自身 + 其直接二级子类中 is_show=1 的 id。
     * 传入一级分类时实现“自动展开旗下全部有效二级子类”；传入二级分类时只返回自身。
     */
    List<Long> selectSearchCategoryIds(@Param("categoryId") Long categoryId);

    /** B28 两级分类树：只查询 is_show=1 的一级节点及其 is_show=1 的二级子节点。 */
    List<CategoryTreeVO> selectVisibleTree();
}
