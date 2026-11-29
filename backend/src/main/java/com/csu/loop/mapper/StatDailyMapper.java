package com.csu.loop.mapper;

import com.csu.loop.entity.StatDaily;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 stat_daily 基础 Mapper
 */
public interface StatDailyMapper {

    StatDaily selectById(@Param("id") Long id);

    int insert(StatDaily record);

    int updateById(StatDaily record);
}
