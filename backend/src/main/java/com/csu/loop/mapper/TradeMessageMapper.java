package com.csu.loop.mapper;

import com.csu.loop.entity.TradeMessage;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 trade_message Mapper（含 X09 消息去重与 X08 会话历史）
 *
 * <p>去重键 {@code uk_message_request(thread_id, sender_id, request_key)}：同一发送者同一请求键
 * 在同一会话内只允许一条消息，重试必须回查原消息返回而不是再插一条。</p>
 */
public interface TradeMessageMapper {

    TradeMessage selectById(@Param("id") Long id);

    int insert(TradeMessage record);

    int updateById(TradeMessage record);

    /**
     * X09 消息幂等去重：同一会话内同一发送者同一请求键只应存在一条消息
     */
    TradeMessage selectByRequestKey(@Param("threadId") Long threadId,
                                    @Param("senderId") Long senderId,
                                    @Param("requestKey") String requestKey);

    /**
     * X08 会话历史分页（新→旧，PageHelper 物理分页；前端渲染前需反转）
     */
    List<TradeMessage> selectHistory(@Param("threadId") Long threadId);

    /**
     * X08 会话列表摘要：取该会话最近一条消息（文本或报价）
     */
    TradeMessage selectLatestByThread(@Param("threadId") Long threadId);
}
