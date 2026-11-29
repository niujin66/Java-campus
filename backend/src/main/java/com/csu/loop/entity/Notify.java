package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 notify
 */
public class Notify {

    private Long id;

    private Long userId;

    private String title;

    private String content;

    private String notifyType;

    private Integer isRead;

    private LocalDateTime createTime;

    private Long refId;

    private Long senderId;

    private String decision;

    private String requestKey;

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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getNotifyType() {
        return notifyType;
    }

    public void setNotifyType(String notifyType) {
        this.notifyType = notifyType;
    }

    public Integer getIsRead() {
        return isRead;
    }

    public void setIsRead(Integer isRead) {
        this.isRead = isRead;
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

    public Long getSenderId() {
        return senderId;
    }

    public void setSenderId(Long senderId) {
        this.senderId = senderId;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    @Override
    public String toString() {
        return "Notify{" +
                "id=" + id + ", " +
                "userId=" + userId + ", " +
                "title=" + title + ", " +
                "content=" + content + ", " +
                "notifyType=" + notifyType + ", " +
                "isRead=" + isRead + ", " +
                "createTime=" + createTime + ", " +
                "refId=" + refId + ", " +
                "senderId=" + senderId + ", " +
                "decision=" + decision + ", " +
                "requestKey=" + requestKey +
                "};";
    }
}
