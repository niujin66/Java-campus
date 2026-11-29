package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 donation
 */
public class Donation {

    private Long id;

    private Long itemId;

    private Long donorId;

    private Long clubId;

    private Integer auditStatus;

    private String auditUser;

    private LocalDateTime auditTime;

    private String auditRemark;

    private String certificateNo;

    private LocalDateTime createTime;

    private Integer receivedQty;

    private Integer distributedQty;

    private LocalDateTime distributedAt;

    private String verifyToken;

    private Integer declaredQty;

    private String distributionLog;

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

    public Long getDonorId() {
        return donorId;
    }

    public void setDonorId(Long donorId) {
        this.donorId = donorId;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public Integer getAuditStatus() {
        return auditStatus;
    }

    public void setAuditStatus(Integer auditStatus) {
        this.auditStatus = auditStatus;
    }

    public String getAuditUser() {
        return auditUser;
    }

    public void setAuditUser(String auditUser) {
        this.auditUser = auditUser;
    }

    public LocalDateTime getAuditTime() {
        return auditTime;
    }

    public void setAuditTime(LocalDateTime auditTime) {
        this.auditTime = auditTime;
    }

    public String getAuditRemark() {
        return auditRemark;
    }

    public void setAuditRemark(String auditRemark) {
        this.auditRemark = auditRemark;
    }

    public String getCertificateNo() {
        return certificateNo;
    }

    public void setCertificateNo(String certificateNo) {
        this.certificateNo = certificateNo;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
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

    public LocalDateTime getDistributedAt() {
        return distributedAt;
    }

    public void setDistributedAt(LocalDateTime distributedAt) {
        this.distributedAt = distributedAt;
    }

    public String getVerifyToken() {
        return verifyToken;
    }

    public void setVerifyToken(String verifyToken) {
        this.verifyToken = verifyToken;
    }

    public Integer getDeclaredQty() {
        return declaredQty;
    }

    public void setDeclaredQty(Integer declaredQty) {
        this.declaredQty = declaredQty;
    }

    public String getDistributionLog() {
        return distributionLog;
    }

    public void setDistributionLog(String distributionLog) {
        this.distributionLog = distributionLog;
    }

    @Override
    public String toString() {
        return "Donation{" +
                "id=" + id + ", " +
                "itemId=" + itemId + ", " +
                "donorId=" + donorId + ", " +
                "clubId=" + clubId + ", " +
                "auditStatus=" + auditStatus + ", " +
                "auditUser=" + auditUser + ", " +
                "auditTime=" + auditTime + ", " +
                "auditRemark=" + auditRemark + ", " +
                "certificateNo=" + certificateNo + ", " +
                "createTime=" + createTime + ", " +
                "receivedQty=" + receivedQty + ", " +
                "distributedQty=" + distributedQty + ", " +
                "distributedAt=" + distributedAt + ", " +
                "verifyToken=" + verifyToken + ", " +
                "declaredQty=" + declaredQty + ", " +
                "distributionLog=" + distributionLog +
                "};";
    }
}
