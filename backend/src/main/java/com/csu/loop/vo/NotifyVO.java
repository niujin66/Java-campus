package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * B32 站内通知出参（字段严格对齐概要设计 V1.5「数据投影与敏感字段」的 {@code NotifyView}）。
 */
public record NotifyVO(Long notifyId, String title, String content, String notifyType, Integer isRead,
                       LocalDateTime createTime, Long refId, String decision) {
}
