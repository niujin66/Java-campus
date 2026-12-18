package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * X12 凭证公开验真脱敏出参（严禁含学号、联系方式、真实姓名）
 */
public class DonationVerifyVO {

    private String certificateNo;
    private String clubName;
    private String itemTitle;
    private Integer receivedQty;
    private LocalDateTime auditTime;

    public String getCertificateNo() {
        return certificateNo;
    }

    public void setCertificateNo(String certificateNo) {
        this.certificateNo = certificateNo;
    }

    public String getClubName() {
        return clubName;
    }

    public void setClubName(String clubName) {
        this.clubName = clubName;
    }

    public String getItemTitle() {
        return itemTitle;
    }

    public void setItemTitle(String itemTitle) {
        this.itemTitle = itemTitle;
    }

    public Integer getReceivedQty() {
        return receivedQty;
    }

    public void setReceivedQty(Integer receivedQty) {
        this.receivedQty = receivedQty;
    }

    public LocalDateTime getAuditTime() {
        return auditTime;
    }

    public void setAuditTime(LocalDateTime auditTime) {
        this.auditTime = auditTime;
    }
}
