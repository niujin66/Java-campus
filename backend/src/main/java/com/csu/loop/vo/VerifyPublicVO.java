package com.csu.loop.vo;

/**
 * X12 公开验真结果（严格脱敏：不包含学号、邮箱、联系方式、捐赠人标识）。
 */
public class VerifyPublicVO {

    private String certificateNo;

    private String clubName;

    private String itemTitle;

    private Integer receivedQty;

    private String auditTime;

    private Boolean valid;

    public VerifyPublicVO() {
    }

    public VerifyPublicVO(String certificateNo, String clubName, String itemTitle, Integer receivedQty,
                          String auditTime, Boolean valid) {
        this.certificateNo = certificateNo;
        this.clubName = clubName;
        this.itemTitle = itemTitle;
        this.receivedQty = receivedQty;
        this.auditTime = auditTime;
        this.valid = valid;
    }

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

    public String getAuditTime() {
        return auditTime;
    }

    public void setAuditTime(String auditTime) {
        this.auditTime = auditTime;
    }

    public Boolean getValid() {
        return valid;
    }

    public void setValid(Boolean valid) {
        this.valid = valid;
    }
}
