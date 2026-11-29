package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 trade_thread
 */
public class TradeThread {

    private Long id;

    private Long itemId;

    private Long initiatorId;

    private Long ownerId;

    private Integer version;

    private Long latestQuoteId;

    private LocalDateTime lastMessageTime;

    private Long orderId;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public Long getInitiatorId() {
        return initiatorId;
    }

    public void setInitiatorId(Long initiatorId) {
        this.initiatorId = initiatorId;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(Long ownerId) {
        this.ownerId = ownerId;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public Long getLatestQuoteId() {
        return latestQuoteId;
    }

    public void setLatestQuoteId(Long latestQuoteId) {
        this.latestQuoteId = latestQuoteId;
    }

    public LocalDateTime getLastMessageTime() {
        return lastMessageTime;
    }

    public void setLastMessageTime(LocalDateTime lastMessageTime) {
        this.lastMessageTime = lastMessageTime;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    @Override
    public String toString() {
        return "TradeThread{" +
                "id=" + id + ", " +
                "itemId=" + itemId + ", " +
                "initiatorId=" + initiatorId + ", " +
                "ownerId=" + ownerId + ", " +
                "version=" + version + ", " +
                "latestQuoteId=" + latestQuoteId + ", " +
                "lastMessageTime=" + lastMessageTime + ", " +
                "orderId=" + orderId + ", " +
                "createTime=" + createTime +
                "};";
    }
}
