package com.csu.loop.mapper;

import com.csu.loop.entity.Activity;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 activity 基础 Mapper
 */
public interface ActivityMapper {

    Activity selectById(@Param("id") Long id);

    int insert(Activity record);

    int updateById(Activity record);
}
