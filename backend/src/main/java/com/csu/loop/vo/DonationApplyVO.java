package com.csu.loop.vo;

/**
 * B18 捐赠申请结果。
 */
public class DonationApplyVO {

    private Long donationId;

    private Integer auditStatus;

    public DonationApplyVO() {
    }

    public DonationApplyVO(Long donationId, Integer auditStatus) {
        this.donationId = donationId;
        this.auditStatus = auditStatus;
    }

    public Long getDonationId() {
        return donationId;
    }

    public void setDonationId(Long donationId) {
        this.donationId = donationId;
    }

    public Integer getAuditStatus() {
        return auditStatus;
    }

    public void setAuditStatus(Integer auditStatus) {
        this.auditStatus = auditStatus;
    }
}
