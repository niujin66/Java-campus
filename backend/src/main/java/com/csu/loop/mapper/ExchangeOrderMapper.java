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

    /**
     * B30 核销定位：核销令牌全局唯一（uk_order_verify），据令牌反查流转单
     */
    ExchangeOrder selectByVerifyCode(@Param("verifyCode") String verifyCode);

    List<ExchangeOrder> selectMyOrders(@Param("userId") Long userId, @Param("orderStatus") Integer orderStatus);

    int updateStatusConditionally(@Param("id") Long id,
                                  @Param("expectedStatus") Integer expectedStatus,
                                  @Param("targetStatus") Integer targetStatus,
                                  @Param("closeReason") String closeReason,
                                  @Param("finishTime") LocalDateTime finishTime);

    int updateServiceProgressConditionally(@Param("id") Long id,
                                           @Param("expectedProgress") Integer expectedProgress,
                                           @Param("targetProgress") Integer targetProgress);

    /**
     * B29 预约/改约条件更新（乐观锁 + 状态机 + 版本轮换 + 令牌轮换，一条 SQL 原子完成）。
     *
     * <p>CAS 条件 {@code WHERE id=? AND order_status=? AND appoint_version=?}：并发改约时最多只有一方命中，
     * 另一方影响行数为 0，由 Service 抛 2017；同时 {@code verify_code} 被整体覆写，
     * 上一版本的核销令牌即刻失效（旧码核销自然落 2011）。</p>
     */
    int updateAppointConditionally(@Param("id") Long id,
                                   @Param("expectedStatus") Integer expectedStatus,
                                   @Param("targetStatus") Integer targetStatus,
                                   @Param("expectedVersion") Integer expectedVersion,
                                   @Param("targetVersion") Integer targetVersion,
                                   @Param("appointTime") LocalDateTime appointTime,
                                   @Param("appointPlace") String appointPlace,
                                   @Param("verifyCode") String verifyCode,
                                   @Param("verifyExpiresAt") LocalDateTime verifyExpiresAt);

    /**
     * CloseOrderTask 超时扫描：待面交且预约时间早于 deadline 的在途单（按预约时间升序、LIMIT 限流）
     */
    List<ExchangeOrder> selectOverduePendingMeetOrders(@Param("deadline") LocalDateTime deadline,
                                                       @Param("pendingStatus") Integer pendingStatus,
                                                       @Param("limit") int limit);
}
