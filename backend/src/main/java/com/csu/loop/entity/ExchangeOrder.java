package com.csu.loop.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 对应数据表 exchange_order
 */
public class ExchangeOrder {

    private Long id;

    private String orderNo;

    private Long itemId;

    private Long fromUserId;

    private Long toUserId;

    private String tradeMode;

    private Long offerItemId;

    private Integer orderStatus;

    private LocalDateTime appointTime;

    private String appointPlace;

    private String verifyCode;

    private LocalDateTime finishTime;

    private String closeReason;

    private LocalDateTime createTime;

    private BigDecimal dealPrice;

    private String settlement;

    private Long quoteMessageId;

    private Long serviceProviderId;

    private String serviceTerms;

    private LocalDateTime serviceDue;

    private String serviceDelivery;

    private Integer serviceProgress;

    private Integer appointVersion;

    private LocalDateTime verifyExpiresAt;

    private String requestKey;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public Long getFromUserId() {
        return fromUserId;
    }

    public void setFromUserId(Long fromUserId) {
        this.fromUserId = fromUserId;
    }

    public Long getToUserId() {
        return toUserId;
    }

    public void setToUserId(Long toUserId) {
        this.toUserId = toUserId;
    }

    public String getTradeMode() {
        return tradeMode;
    }

    public void setTradeMode(String tradeMode) {
        this.tradeMode = tradeMode;
    }

    public Long getOfferItemId() {
        return offerItemId;
    }

    public void setOfferItemId(Long offerItemId) {
        this.offerItemId = offerItemId;
    }

    public Integer getOrderStatus() {
        return orderStatus;
    }

    public void setOrderStatus(Integer orderStatus) {
        this.orderStatus = orderStatus;
    }

    public LocalDateTime getAppointTime() {
        return appointTime;
    }

    public void setAppointTime(LocalDateTime appointTime) {
        this.appointTime = appointTime;
    }

    public String getAppointPlace() {
        return appointPlace;
    }

    public void setAppointPlace(String appointPlace) {
        this.appointPlace = appointPlace;
    }

    public String getVerifyCode() {
        return verifyCode;
    }

    public void setVerifyCode(String verifyCode) {
        this.verifyCode = verifyCode;
    }

    public LocalDateTime getFinishTime() {
        return finishTime;
    }

    public void setFinishTime(LocalDateTime finishTime) {
        this.finishTime = finishTime;
    }

    public String getCloseReason() {
        return closeReason;
    }

    public void setCloseReason(String closeReason) {
        this.closeReason = closeReason;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public BigDecimal getDealPrice() {
        return dealPrice;
    }

    public void setDealPrice(BigDecimal dealPrice) {
        this.dealPrice = dealPrice;
    }

    public String getSettlement() {
        return settlement;
    }

    public void setSettlement(String settlement) {
        this.settlement = settlement;
    }

    public Long getQuoteMessageId() {
        return quoteMessageId;
    }

    public void setQuoteMessageId(Long quoteMessageId) {
        this.quoteMessageId = quoteMessageId;
    }

    public Long getServiceProviderId() {
        return serviceProviderId;
    }

    public void setServiceProviderId(Long serviceProviderId) {
        this.serviceProviderId = serviceProviderId;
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

    public Integer getServiceProgress() {
        return serviceProgress;
    }

    public void setServiceProgress(Integer serviceProgress) {
        this.serviceProgress = serviceProgress;
    }

    public Integer getAppointVersion() {
        return appointVersion;
    }

    public void setAppointVersion(Integer appointVersion) {
        this.appointVersion = appointVersion;
    }

    public LocalDateTime getVerifyExpiresAt() {
        return verifyExpiresAt;
    }

    public void setVerifyExpiresAt(LocalDateTime verifyExpiresAt) {
        this.verifyExpiresAt = verifyExpiresAt;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    @Override
    public String toString() {
        return "ExchangeOrder{" +
                "id=" + id + ", " +
                "orderNo=" + orderNo + ", " +
                "itemId=" + itemId + ", " +
                "fromUserId=" + fromUserId + ", " +
                "toUserId=" + toUserId + ", " +
                "tradeMode=" + tradeMode + ", " +
                "offerItemId=" + offerItemId + ", " +
                "orderStatus=" + orderStatus + ", " +
                "appointTime=" + appointTime + ", " +
                "appointPlace=" + appointPlace + ", " +
                "verifyCode=" + verifyCode + ", " +
                "finishTime=" + finishTime + ", " +
                "closeReason=" + closeReason + ", " +
                "createTime=" + createTime + ", " +
                "dealPrice=" + dealPrice + ", " +
                "settlement=" + settlement + ", " +
                "quoteMessageId=" + quoteMessageId + ", " +
                "serviceProviderId=" + serviceProviderId + ", " +
                "serviceTerms=" + serviceTerms + ", " +
                "serviceDue=" + serviceDue + ", " +
                "serviceDelivery=" + serviceDelivery + ", " +
                "serviceProgress=" + serviceProgress + ", " +
                "appointVersion=" + appointVersion + ", " +
                "verifyExpiresAt=" + verifyExpiresAt + ", " +
                "requestKey=" + requestKey +
                "};";
    }
}
