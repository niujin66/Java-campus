package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 review
 */
public class Review {

    private Long id;

    private Long orderId;

    private Long fromUserId;

    private Long toUserId;

    private Integer score;

    private String content;

    private String tags;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getFromUserId() {
        return fromUserId;
    }

    public void setFromUserId(Long fromUserId) {
        this.fromUserId = fromUserId;
    }

    public Long getToUserId() {
        return toUserId;
    }

    public void setToUserId(Long toUserId) {
        this.toUserId = toUserId;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    @Override
    public String toString() {
        return "Review{" +
                "id=" + id + ", " +
                "orderId=" + orderId + ", " +
                "fromUserId=" + fromUserId + ", " +
                "toUserId=" + toUserId + ", " +
                "score=" + score + ", " +
                "content=" + content + ", " +
                "tags=" + tags + ", " +
                "createTime=" + createTime +
                "};";
    }
}
