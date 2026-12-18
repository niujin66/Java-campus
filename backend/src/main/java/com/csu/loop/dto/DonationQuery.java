package com.csu.loop.dto;

/**
 * B19 捐赠列表查询参数。
 */
public class DonationQuery extends PageQuery {

    /** 0 待审 / 1 通过 / 2 驳回，空表示全部 */
    private Integer auditStatus;

    public Integer getAuditStatus() {
        return auditStatus;
    }

    public void setAuditStatus(Integer auditStatus) {
        this.auditStatus = auditStatus;
    }
}
