package com.csu.loop.mapper;

import com.csu.loop.entity.ExchangeOrder;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据表 exchange_order Mapper
 */
public interface ExchangeOrderMapper {

    ExchangeOrder selectById(@Param("id") Long id);

    int insert(ExchangeOrder record);

    int updateById(ExchangeOrder record);

    ExchangeOrder selectByRequestKey(@Param("fromUserId") Long fromUserId, @Param("requestKey") String requestKey);

    ExchangeOrder selectByQuoteMessageId(@Param("quoteMessageId") Long quoteMessageId);

    List<ExchangeOrder> selectMyOrders(@Param("userId") Long userId, @Param("orderStatus") Integer orderStatus);

    int updateStatusConditionally(@Param("id") Long id,
                                  @Param("expectedStatus") Integer expectedStatus,
                                  @Param("targetStatus") Integer targetStatus,
                                  @Param("closeReason") String closeReason,
                                  @Param("finishTime") LocalDateTime finishTime);

    int updateServiceProgressConditionally(@Param("id") Long id,
                                           @Param("expectedProgress") Integer expectedProgress,
                                           @Param("targetProgress") Integer targetProgress);
}
