package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 credit_log
 */
public class CreditLog {

    private Long id;

    private Long userId;

    private Integer changeValue;

    private String reasonType;

    private Long refId;

    private String remark;

    private LocalDateTime createTime;

    private String eventKey;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Integer getChangeValue() {
        return changeValue;
    }

    public void setChangeValue(Integer changeValue) {
        this.changeValue = changeValue;
    }

    public String getReasonType() {
        return reasonType;
    }

    public void setReasonType(String reasonType) {
        this.reasonType = reasonType;
    }

    public Long getRefId() {
        return refId;
    }

    public void setRefId(Long refId) {
        this.refId = refId;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public String getEventKey() {
        return eventKey;
    }

    public void setEventKey(String eventKey) {
        this.eventKey = eventKey;
    }

    @Override
    public String toString() {
        return "CreditLog{" +
                "id=" + id + ", " +
                "userId=" + userId + ", " +
                "changeValue=" + changeValue + ", " +
                "reasonType=" + reasonType + ", " +
                "refId=" + refId + ", " +
                "remark=" + remark + ", " +
                "createTime=" + createTime + ", " +
                "eventKey=" + eventKey +
                "};";
    }
}
