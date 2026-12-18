package com.csu.loop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * B06 {@code GET /api/item/my} 列表出参（06 我的闲置）。
 *
 * <p>只暴露物主自己需要的字段：批次余量 {@code batchRemaining} 用于展示「同批还剩几件在售」，
 * {@code lockKind} / {@code lockRefId} 用于「锁定中」状态直接跳转到对应流转单 / 捐赠单。
 * 绝不返回 Entity，也不含任何他人隐私字段。
 */
public class MyItemVO {

    private Long id;
    private String title;
    private Long categoryId;
    private String categoryName;
    private String conditionLevel;
    /** exchange / consign。 */
    private String tradeMode;
    private BigDecimal price;
    private String expectItem;
    private String campus;
    private String tradePlace;
    private String coverUrl;
    /** 0 待审核 / 1 在售 / 2 锁定 / 3 已完成 / 4 已下架。 */
    private Integer status;
    private Integer viewCount;
    /** offer / wanted。 */
    private String listingKind;
    private LocalDateTime urgentUntil;
    private String batchKey;
    private Integer batchPos;
    private LocalDateTime pickupFrom;
    private LocalDateTime pickupUntil;
    private Integer allowSkill;
    /** order / donation，为空表示未被占用。 */
    private String lockKind;
    private Long lockRefId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 图片列表（按 sort_no 升序，第一张即封面）。 */
    private List<String> images;
    /** 同批仍在售（status=1 且未删除）的余量；无批次时为 null。 */
    private Integer batchRemaining;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getExpectItem() {
        return expectItem;
    }

    public void setExpectItem(String expectItem) {
        this.expectItem = expectItem;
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
}
