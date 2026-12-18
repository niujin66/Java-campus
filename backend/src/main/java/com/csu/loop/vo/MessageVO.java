package com.csu.loop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * X08 会话消息出参（字段严格对齐概要设计 {@code MessageView}）。
 *
 * <p>{@code kind='quote'} 的报价卡带 {@code quoteVersion/settlement/dealPrice/offerItemId/serviceTerms/...}；
 * 历史失效报价与当前有效报价由前端按 {@code quoteVersion} 与会话 {@code latestQuoteId} 区分。</p>
 */
public record MessageVO(Long messageId, Long senderId, String kind, String content, Integer quoteVersion,
                        String settlement, BigDecimal dealPrice, Long offerItemId, String serviceTerms,
                        LocalDateTime createTime, LocalDateTime serviceDue, String serviceDelivery) {
}
