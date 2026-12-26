package com.csu.loop.vo;

import com.csu.loop.entity.Item;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PendingItemVO(Long itemId, Long ownerId, String title, Long categoryId, String conditionLevel,
                            String campus, String tradeMode, String listingKind, BigDecimal price,
                            String description, String coverUrl, Integer status, LocalDateTime urgentUntil,
                            String batchKey, Integer allowSkill, LocalDateTime createTime) {
    public static PendingItemVO from(Item item) {
        return new PendingItemVO(item.getId(), item.getOwnerId(), item.getTitle(), item.getCategoryId(),
                item.getConditionLevel(), item.getCampus(), item.getTradeMode(), item.getListingKind(),
                item.getPrice(), item.getDescription(), item.getCoverUrl(), item.getStatus(),
                item.getUrgentUntil(), item.getBatchKey(), item.getAllowSkill(), item.getCreateTime());
    }
}
