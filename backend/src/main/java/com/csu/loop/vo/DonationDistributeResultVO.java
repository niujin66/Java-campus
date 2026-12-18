package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * X11 社团登记累计发放返回视图
 */
public class DonationDistributeResultVO {

    private Long donationId;
    private Integer receivedQty;
    private Integer distributedQty;
    private Integer remainingQty;
    private LocalDateTime distributedAt;

    public Long getDonationId() {
        return donationId;
    }

    public void setDonationId(Long donationId) {
        this.donationId = donationId;
    }

    public Integer getReceivedQty() {
        return receivedQty;
    }

    public void setReceivedQty(Integer receivedQty) {
        this.receivedQty = receivedQty;
    }

    public Integer getDistributedQty() {
        return distributedQty;
    }

    public void setDistributedQty(Integer distributedQty) {
        this.distributedQty = distributedQty;
    }

    public Integer getRemainingQty() {
        return remainingQty;
    }

    public void setRemainingQty(Integer remainingQty) {
        this.remainingQty = remainingQty;
    }

    public LocalDateTime getDistributedAt() {
        return distributedAt;
    }

    public void setDistributedAt(LocalDateTime distributedAt) {
        this.distributedAt = distributedAt;
    }
}
