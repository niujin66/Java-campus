package com.csu.loop.mapper;

import com.csu.loop.entity.Category;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 category 基础 Mapper
 */
public interface CategoryMapper {

    Category selectById(@Param("id") Long id);

    int insert(Category record);

    int updateById(Category record);
}
