package com.csu.loop.vo;

/**
 * X09 动作出参（概要设计：{@code conversationId, messageId?, version, orderId?}）。
 *
 * <ul>
 *   <li>{@code send}/{@code quote}/{@code reject}/{@code withdraw}：返回 {@code messageId} 与推进后的 {@code version}；</li>
 *   <li>{@code accept}：额外返回 {@code orderId}（同一报价重试永远返回同一张单）。</li>
 * </ul>
 */
public record ConversationActionVO(Long conversationId, Long messageId, Integer version, Long orderId) {
}
