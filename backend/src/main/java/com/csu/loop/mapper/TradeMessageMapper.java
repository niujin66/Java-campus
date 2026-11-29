package com.csu.loop.mapper;

import com.csu.loop.entity.TradeMessage;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 trade_message 基础 Mapper
 */
public interface TradeMessageMapper {

    TradeMessage selectById(@Param("id") Long id);

    int insert(TradeMessage record);

    int updateById(TradeMessage record);
}
