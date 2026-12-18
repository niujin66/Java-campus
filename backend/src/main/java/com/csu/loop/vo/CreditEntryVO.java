package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * 信用流水摘要出参（X06 近几笔 / 信用档案流水）。
 *
 * <p>对齐概要设计 CreditEntry：creditLogId、changeValue、reasonType、refId、remark、createTime。
 * 不返回 userId 等他人可推断字段。
 */
public record CreditEntryVO(
        Long creditLogId,
        Integer changeValue,
        String reasonType,
        Long refId,
        String remark,
        LocalDateTime createTime
) {
}
