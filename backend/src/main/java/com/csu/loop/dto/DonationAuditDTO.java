package com.csu.loop.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B20 捐赠审核入参。
 */
public class DonationAuditDTO {

    @NotNull(message = "捐赠申请ID不能为空")
    private Long donationId;

    /** true 通过 / false 驳回 */
    @NotNull(message = "审核结果不能为空")
    private Boolean pass;

    private Integer receivedQty;

    @Size(max = 255, message = "审核意见长度不能超过255字")
    private String remark;

    public Long getDonationId() {
        return donationId;
    }

    public void setDonationId(Long donationId) {
        this.donationId = donationId;
    }

    public Boolean getPass() {
        return pass;
    }

    public void setPass(Boolean pass) {
        this.pass = pass;
    }

    public Integer getReceivedQty() {
        return receivedQty;
    }

    public void setReceivedQty(Integer receivedQty) {
        this.receivedQty = receivedQty;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }
}
