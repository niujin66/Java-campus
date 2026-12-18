package com.csu.loop.vo;

/**
 * X08 带 {@code conversationId} 时的出参：{@code {conversation, history:Page<MessageView>}}。
 *
 * <p>{@code history} 为倒序（新→旧，page=1 即最近一页），前端渲染前需反转。</p>
 */
public record ConversationDetailVO(ConversationVO conversation, PageResult<MessageVO> history) {
}
