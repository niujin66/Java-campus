package com.csu.loop.mapper;

import com.csu.loop.entity.OperLog;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 oper_log 基础 Mapper
 */
public interface OperLogMapper {

    OperLog selectById(@Param("id") Long id);

    int insert(OperLog record);

    int updateById(OperLog record);
}
