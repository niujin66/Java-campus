package com.csu.loop.mapper;

import com.csu.loop.entity.Notify;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 notify 基础 Mapper
 */
public interface NotifyMapper {

    Notify selectById(@Param("id") Long id);

    int insert(Notify record);

    int updateById(Notify record);
}
