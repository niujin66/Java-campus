package com.csu.loop.mapper;

import com.csu.loop.entity.CreditLog;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 credit_log 基础 Mapper
 */
public interface CreditLogMapper {

    CreditLog selectById(@Param("id") Long id);

    int insert(CreditLog record);

    int updateById(CreditLog record);
}
