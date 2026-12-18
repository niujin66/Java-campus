package com.csu.loop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * X08 交易会话出参（概要设计 {@code ConversationView} + UI 15 渲染所需的只读超集）。
 *
 * <p>契约字段：{@code conversationId, itemId, initiatorId, ownerId, version, latestQuoteId, lastMessageTime, orderId?}；
 * 超集字段（{@code peerId/peerName/itemTitle/itemPrice/lastMessage* }）只用于消息中心列表与摘要渲染，
 * 均取自当前用户已参与的会话，不泄露第三方数据。</p>
 *
 * <p><b>没有 {@code unread} 字段</b>：{@code trade_message} 在冻结 schema 中没有任何已读标记列，
 * 交易会话的未读状态无法持久化，未读角标只服务于 {@code notify}（B34）。</p>
 */
public record ConversationVO(Long conversationId, Long itemId, Long initiatorId, Long ownerId,
                             Integer version, Long latestQuoteId, LocalDateTime lastMessageTime, Long orderId,
                             Long peerId, String peerName, String itemTitle, BigDecimal itemPrice,
                             String lastMessageKind, Long lastMessageSenderId, String lastMessagePreview) {
}
