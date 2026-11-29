package com.csu.loop.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 对应数据表 trade_message
 */
public class TradeMessage {

    private Long id;

    private Integer threadId;

    private Long senderId;

    private String requestKey;

    private String kind;

    private String content;

    private Integer quoteVersion;

    private String settlement;

    private BigDecimal dealPrice;

    private Long offerItemId;

    private String serviceTerms;

    private LocalDateTime serviceDue;

    private String serviceDelivery;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getThreadId() {
        return threadId;
    }

    public void setThreadId(Integer threadId) {
        this.threadId = threadId;
    }

    public Long getSenderId() {
        return senderId;
    }

    public void setSenderId(Long senderId) {
        this.senderId = senderId;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getQuoteVersion() {
        return quoteVersion;
    }

    public void setQuoteVersion(Integer quoteVersion) {
        this.quoteVersion = quoteVersion;
    }

    public String getSettlement() {
        return settlement;
    }

    public void setSettlement(String settlement) {
        this.settlement = settlement;
    }

    public BigDecimal getDealPrice() {
        return dealPrice;
    }

    public void setDealPrice(BigDecimal dealPrice) {
        this.dealPrice = dealPrice;
    }

    public Long getOfferItemId() {
        return offerItemId;
    }

    public void setOfferItemId(Long offerItemId) {
        this.offerItemId = offerItemId;
    }

    public String getServiceTerms() {
        return serviceTerms;
    }

    public void setServiceTerms(String serviceTerms) {
        this.serviceTerms = serviceTerms;
    }

    public LocalDateTime getServiceDue() {
        return serviceDue;
    }

    public void setServiceDue(LocalDateTime serviceDue) {
        this.serviceDue = serviceDue;
    }

    public String getServiceDelivery() {
        return serviceDelivery;
    }

    public void setServiceDelivery(String serviceDelivery) {
        this.serviceDelivery = serviceDelivery;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    @Override
    public String toString() {
        return "TradeMessage{" +
                "id=" + id + ", " +
                "threadId=" + threadId + ", " +
                "senderId=" + senderId + ", " +
                "requestKey=" + requestKey + ", " +
                "kind=" + kind + ", " +
                "content=" + content + ", " +
                "quoteVersion=" + quoteVersion + ", " +
                "settlement=" + settlement + ", " +
                "dealPrice=" + dealPrice + ", " +
                "offerItemId=" + offerItemId + ", " +
                "serviceTerms=" + serviceTerms + ", " +
                "serviceDue=" + serviceDue + ", " +
                "serviceDelivery=" + serviceDelivery + ", " +
                "createTime=" + createTime +
                "};";
    }
}
