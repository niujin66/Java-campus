package com.csu.loop.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 对应数据表 stat_daily
 */
public class StatDaily {

    private Long id;

    private LocalDate statDate;

    private String campus;

    private Integer itemCount;

    private Integer completedOrderCount;

    private Integer donationCount;

    private Integer breachCount;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDate getStatDate() {
        return statDate;
    }

    public void setStatDate(LocalDate statDate) {
        this.statDate = statDate;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public Integer getItemCount() {
        return itemCount;
    }

    public void setItemCount(Integer itemCount) {
        this.itemCount = itemCount;
    }

    public Integer getCompletedOrderCount() {
        return completedOrderCount;
    }

    public void setCompletedOrderCount(Integer completedOrderCount) {
        this.completedOrderCount = completedOrderCount;
    }

    public Integer getDonationCount() {
        return donationCount;
    }

    public void setDonationCount(Integer donationCount) {
        this.donationCount = donationCount;
    }

    public Integer getBreachCount() {
        return breachCount;
    }

    public void setBreachCount(Integer breachCount) {
        this.breachCount = breachCount;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }

    @Override
    public String toString() {
        return "StatDaily{" +
                "id=" + id + ", " +
                "statDate=" + statDate + ", " +
                "campus=" + campus + ", " +
                "itemCount=" + itemCount + ", " +
                "completedOrderCount=" + completedOrderCount + ", " +
                "donationCount=" + donationCount + ", " +
                "breachCount=" + breachCount + ", " +
                "createTime=" + createTime + ", " +
                "updateTime=" + updateTime +
                "};";
    }
}
