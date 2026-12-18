package com.csu.loop.vo;

/**
 * B20 捐赠审核结果。
 */
public class DonationAuditVO {

    private Long donationId;

    private Integer auditStatus;

    private String certificateNo;

    public DonationAuditVO() {
    }

    public DonationAuditVO(Long donationId, Integer auditStatus, String certificateNo) {
        this.donationId = donationId;
        this.auditStatus = auditStatus;
        this.certificateNo = certificateNo;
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

    public String getCertificateNo() {
        return certificateNo;
    }

    public void setCertificateNo(String certificateNo) {
        this.certificateNo = certificateNo;
    }
}
