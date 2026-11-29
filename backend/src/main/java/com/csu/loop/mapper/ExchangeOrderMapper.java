package com.csu.loop.mapper;

import com.csu.loop.entity.ExchangeOrder;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 exchange_order 基础 Mapper
 */
public interface ExchangeOrderMapper {

    ExchangeOrder selectById(@Param("id") Long id);

    int insert(ExchangeOrder record);

    int updateById(ExchangeOrder record);
}
