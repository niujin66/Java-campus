package com.csu.loop.vo;

/**
 * X11 捐赠发放登记结果。
 */
public class DistributeVO {

    private Long donationId;

    private Integer receivedQty;

    private Integer distributedQty;

    private String distributedAt;

    public DistributeVO() {
    }

    public DistributeVO(Long donationId, Integer receivedQty, Integer distributedQty, String distributedAt) {
        this.donationId = donationId;
        this.receivedQty = receivedQty;
        this.distributedQty = distributedQty;
        this.distributedAt = distributedAt;
    }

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

    public String getDistributedAt() {
        return distributedAt;
    }

    public void setDistributedAt(String distributedAt) {
        this.distributedAt = distributedAt;
    }
}
