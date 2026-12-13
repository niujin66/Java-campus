package com.csu.loop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * B07 {@code GET /api/item/detail} 出参（04 物品详情，公开可读）。
 *
 * <p>只含物品主信息 + 按 sort_no 排序的图片列表 + <b>脱敏</b>发布人信息
 * （昵称 / 诚信分 / 校区 / 学院）；<b>绝不含</b> password、学号明文、联系方式与任何核销码字段。
 */
public class ItemDetailVO {

    private Long id;
    private Long ownerId;
    private String title;
    private Long categoryId;
    private String categoryName;
    private String conditionLevel;
    /** exchange / consign。 */
    private String tradeMode;
    private String expectItem;
    private BigDecimal price;
    private String campus;
    private String tradePlace;
    private String description;
    private String coverUrl;
    /** 0 待审核 / 1 在售 / 2 锁定 / 3 已完成 / 4 已下架。 */
    private Integer status;
    private Integer viewCount;
    /** 逻辑删除标记，仅供 Service 判定可见性。 */
    private Integer isDeleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /** offer / wanted。 */
    private String listingKind;
    private LocalDateTime urgentUntil;
    private String batchKey;
    private Integer batchPos;
    private LocalDateTime pickupFrom;
    private LocalDateTime pickupUntil;
    private Integer allowSkill;
    private String lockKind;
    private Long lockRefId;

    /** 发布人昵称（real_name，非学号）。 */
    private String ownerName;
    private Integer ownerCredit;
    private String ownerCampus;
    private String ownerCollege;

    /** 图片（按 sort_no 升序）。 */
    private List<String> images;
    /** 同批仍在售余量；无批次时为 null。 */
    private Integer batchRemaining;
    /** 当前访问者是否就是物主。 */
    private Boolean mine;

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

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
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

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public Integer getOwnerCredit() {
        return ownerCredit;
    }

    public void setOwnerCredit(Integer ownerCredit) {
        this.ownerCredit = ownerCredit;
    }

    public String getOwnerCampus() {
        return ownerCampus;
    }

    public void setOwnerCampus(String ownerCampus) {
        this.ownerCampus = ownerCampus;
    }

    public String getOwnerCollege() {
        return ownerCollege;
    }

    public void setOwnerCollege(String ownerCollege) {
        this.ownerCollege = ownerCollege;
    }

    public List<String> getImages() {
        return images;
    }

    public void setImages(List<String> images) {
        this.images = images;
    }

    public Integer getBatchRemaining() {
        return batchRemaining;
    }

    public void setBatchRemaining(Integer batchRemaining) {
        this.batchRemaining = batchRemaining;
    }

    public Boolean getMine() {
        return mine;
    }

    public void setMine(Boolean mine) {
        this.mine = mine;
    }
}
