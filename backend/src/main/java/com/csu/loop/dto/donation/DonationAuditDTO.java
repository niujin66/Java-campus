package com.csu.loop.dto.donation;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B20 社团审核捐赠请求参数
 */
public class DonationAuditDTO {

    @NotNull(message = "捐赠单编号不能为空")
    private Long donationId;

    @NotNull(message = "审核结果 pass 不能为空")
    private Boolean pass;

    /** 审核通过时必填：1 <= receivedQty <= declaredQty */
    private Integer receivedQty;

    /** 审核驳回时必填 */
    @Size(max = 255, message = "审核意见不能超过 255 字")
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
