package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 report
 */
public class Report {

    private Long id;

    private Long itemId;

    private Long reporterId;

    private String reportType;

    private String reportContent;

    private Integer handleStatus;

    private String handleUser;

    private LocalDateTime handleTime;

    private LocalDateTime createTime;

    private Long refId;

    private String handleRemark;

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

    public Long getReporterId() {
        return reporterId;
    }

    public void setReporterId(Long reporterId) {
        this.reporterId = reporterId;
    }

    public String getReportType() {
        return reportType;
    }

    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    public String getReportContent() {
        return reportContent;
    }

    public void setReportContent(String reportContent) {
        this.reportContent = reportContent;
    }

    public Integer getHandleStatus() {
        return handleStatus;
    }

    public void setHandleStatus(Integer handleStatus) {
        this.handleStatus = handleStatus;
    }

    public String getHandleUser() {
        return handleUser;
    }

    public void setHandleUser(String handleUser) {
        this.handleUser = handleUser;
    }

    public LocalDateTime getHandleTime() {
        return handleTime;
    }

    public void setHandleTime(LocalDateTime handleTime) {
        this.handleTime = handleTime;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public Long getRefId() {
        return refId;
    }

    public void setRefId(Long refId) {
        this.refId = refId;
    }

    public String getHandleRemark() {
        return handleRemark;
    }

    public void setHandleRemark(String handleRemark) {
        this.handleRemark = handleRemark;
    }

    @Override
    public String toString() {
        return "Report{" +
                "id=" + id + ", " +
                "itemId=" + itemId + ", " +
                "reporterId=" + reporterId + ", " +
                "reportType=" + reportType + ", " +
                "reportContent=" + reportContent + ", " +
                "handleStatus=" + handleStatus + ", " +
                "handleUser=" + handleUser + ", " +
                "handleTime=" + handleTime + ", " +
                "createTime=" + createTime + ", " +
                "refId=" + refId + ", " +
                "handleRemark=" + handleRemark +
                "};";
    }
}
