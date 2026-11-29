package com.csu.loop.mapper;

import com.csu.loop.entity.Review;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 review 基础 Mapper
 */
public interface ReviewMapper {

    Review selectById(@Param("id") Long id);

    int insert(Review record);

    int updateById(Review record);
}
