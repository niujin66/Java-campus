package com.csu.loop.mapper;

import com.csu.loop.entity.TradeThread;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据表 trade_thread Mapper（含 X08/X09 会话复用、协商版本乐观锁）
 *
 * <p>{@code uk_trade_thread(item_id, initiator_id, owner_id)} 是防重复建会话的唯一手段：
 * 先 {@code selectByUniqueKey} 复用，插入撞键时再回查复用。</p>
 */
public interface TradeThreadMapper {

    TradeThread selectById(@Param("id") Long id);

    int insert(TradeThread record);

    int updateById(TradeThread record);

    /**
     * 按唯一键 {@code uk_trade_thread(item_id, initiator_id, owner_id)} 复用会话
     */
    TradeThread selectByUniqueKey(@Param("itemId") Long itemId,
                                  @Param("initiatorId") Long initiatorId,
                                  @Param("ownerId") Long ownerId);

    /**
     * X08 我参与的交易会话（initiator_id 或 owner_id 命中，按 last_message_time 倒序）
     */
    List<TradeThread> selectMine(@Param("userId") Long userId);

    /**
     * X09 报价版本推进（乐观锁）：{@code WHERE id=? AND version=?}，同时刷新当前报价指针与最近消息时间
     */
    int updateQuotePointerConditionally(@Param("id") Long id,
                                       @Param("expectedVersion") Integer expectedVersion,
                                       @Param("targetVersion") Integer targetVersion,
                                       @Param("latestQuoteId") Long latestQuoteId,
                                       @Param("lastMessageTime") LocalDateTime lastMessageTime);

    /**
     * X09 拒绝/撤回报价（乐观锁）：当前报价指针清空（旧报价行仍保留），版本 +1
     */
    int clearQuotePointerConditionally(@Param("id") Long id,
                                      @Param("expectedVersion") Integer expectedVersion,
                                      @Param("targetVersion") Integer targetVersion,
                                      @Param("lastMessageTime") LocalDateTime lastMessageTime);

    /**
     * X09 接受报价后回填正式单号（乐观锁）：{@code WHERE id=? AND version=?}
     */
    int updateOrderConditionally(@Param("id") Long id,
                                @Param("expectedVersion") Integer expectedVersion,
                                @Param("targetVersion") Integer targetVersion,
                                @Param("orderId") Long orderId,
                                @Param("lastMessageTime") LocalDateTime lastMessageTime);

    /**
     * 普通文本消息只刷新最近消息时间（不动协商版本）
     */
    int touchLastMessage(@Param("id") Long id, @Param("lastMessageTime") LocalDateTime lastMessageTime);
}
