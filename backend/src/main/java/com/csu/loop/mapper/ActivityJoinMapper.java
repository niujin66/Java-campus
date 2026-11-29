package com.csu.loop.mapper;

import com.csu.loop.entity.ActivityJoin;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 activity_join 基础 Mapper
 */
public interface ActivityJoinMapper {

    ActivityJoin selectById(@Param("id") Long id);

    int insert(ActivityJoin record);

    int updateById(ActivityJoin record);
}
