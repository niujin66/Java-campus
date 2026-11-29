package com.csu.loop.mapper;

import com.csu.loop.entity.TradeThread;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 trade_thread 基础 Mapper
 */
public interface TradeThreadMapper {

    TradeThread selectById(@Param("id") Long id);

    int insert(TradeThread record);

    int updateById(TradeThread record);
}
