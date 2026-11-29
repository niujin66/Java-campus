package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 activity_join
 */
public class ActivityJoin {

    private Long id;

    private Long activityId;

    private Long userId;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getActivityId() {
        return activityId;
    }

    public void setActivityId(Long activityId) {
        this.activityId = activityId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    @Override
    public String toString() {
        return "ActivityJoin{" +
                "id=" + id + ", " +
                "activityId=" + activityId + ", " +
                "userId=" + userId + ", " +
                "createTime=" + createTime +
                "};";
    }
}
