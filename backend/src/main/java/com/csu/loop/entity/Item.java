package com.csu.loop.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 对应数据表 item
 */
public class Item {

    private Long id;

    private Long ownerId;

    private String title;

    private Long categoryId;

    private String conditionLevel;

    private String tradeMode;

    private String expectItem;

    private BigDecimal price;

    private String campus;

    private String tradePlace;

    private String description;

    private String coverUrl;

    private Integer status;

    private Integer viewCount;

    private Integer isDeleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String listingKind;

    private LocalDateTime urgentUntil;

    private String batchKey;

    private Integer batchPos;

    private LocalDateTime pickupFrom;

    private LocalDateTime pickupUntil;

    private Integer allowSkill;

    private String lockKind;

    private Long lockRefId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(Long ownerId) {
        this.ownerId = ownerId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getConditionLevel() {
        return conditionLevel;
    }

    public void setConditionLevel(String conditionLevel) {
        this.conditionLevel = conditionLevel;
    }

    public String getTradeMode() {
        return tradeMode;
    }

    public void setTradeMode(String tradeMode) {
        this.tradeMode = tradeMode;
    }

    public String getExpectItem() {
        return expectItem;
    }

    public void setExpectItem(String expectItem) {
        this.expectItem = expectItem;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public String getTradePlace() {
        return tradePlace;
    }

    public void setTradePlace(String tradePlace) {
        this.tradePlace = tradePlace;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Integer getViewCount() {
        return viewCount;
    }

    public void setViewCount(Integer viewCount) {
        this.viewCount = viewCount;
    }

    public Integer getIsDeleted() {
        return isDeleted;
    }

    public void setIsDeleted(Integer isDeleted) {
        this.isDeleted = isDeleted;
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

    public String getListingKind() {
        return listingKind;
    }

    public void setListingKind(String listingKind) {
        this.listingKind = listingKind;
    }

    public LocalDateTime getUrgentUntil() {
        return urgentUntil;
    }

    public void setUrgentUntil(LocalDateTime urgentUntil) {
        this.urgentUntil = urgentUntil;
    }

    public String getBatchKey() {
        return batchKey;
    }

    public void setBatchKey(String batchKey) {
        this.batchKey = batchKey;
    }

    public Integer getBatchPos() {
        return batchPos;
    }

    public void setBatchPos(Integer batchPos) {
        this.batchPos = batchPos;
    }

    public LocalDateTime getPickupFrom() {
        return pickupFrom;
    }

    public void setPickupFrom(LocalDateTime pickupFrom) {
        this.pickupFrom = pickupFrom;
    }

    public LocalDateTime getPickupUntil() {
        return pickupUntil;
    }

    public void setPickupUntil(LocalDateTime pickupUntil) {
        this.pickupUntil = pickupUntil;
    }

    public Integer getAllowSkill() {
        return allowSkill;
    }

    public void setAllowSkill(Integer allowSkill) {
        this.allowSkill = allowSkill;
    }

    public String getLockKind() {
        return lockKind;
    }

    public void setLockKind(String lockKind) {
        this.lockKind = lockKind;
    }

    public Long getLockRefId() {
        return lockRefId;
    }

    public void setLockRefId(Long lockRefId) {
        this.lockRefId = lockRefId;
    }

    @Override
    public String toString() {
        return "Item{" +
                "id=" + id + ", " +
                "ownerId=" + ownerId + ", " +
                "title=" + title + ", " +
                "categoryId=" + categoryId + ", " +
                "conditionLevel=" + conditionLevel + ", " +
                "tradeMode=" + tradeMode + ", " +
                "expectItem=" + expectItem + ", " +
                "price=" + price + ", " +
                "campus=" + campus + ", " +
                "tradePlace=" + tradePlace + ", " +
                "description=" + description + ", " +
                "coverUrl=" + coverUrl + ", " +
                "status=" + status + ", " +
                "viewCount=" + viewCount + ", " +
                "isDeleted=" + isDeleted + ", " +
                "createTime=" + createTime + ", " +
                "updateTime=" + updateTime + ", " +
                "listingKind=" + listingKind + ", " +
                "urgentUntil=" + urgentUntil + ", " +
                "batchKey=" + batchKey + ", " +
                "batchPos=" + batchPos + ", " +
                "pickupFrom=" + pickupFrom + ", " +
                "pickupUntil=" + pickupUntil + ", " +
                "allowSkill=" + allowSkill + ", " +
                "lockKind=" + lockKind + ", " +
                "lockRefId=" + lockRefId +
                "};";
    }
}
