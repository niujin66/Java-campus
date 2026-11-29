package com.csu.loop.mapper;

import com.csu.loop.entity.Report;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 report 基础 Mapper
 */
public interface ReportMapper {

    Report selectById(@Param("id") Long id);

    int insert(Report record);

    int updateById(Report record);
}
