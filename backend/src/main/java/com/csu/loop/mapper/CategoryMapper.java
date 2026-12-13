package com.csu.loop.mapper;

import com.csu.loop.entity.Category;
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
}
