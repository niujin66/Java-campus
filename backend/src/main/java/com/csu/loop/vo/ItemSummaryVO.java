package com.csu.loop.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 物品检索列表出参（对齐 DDD V1.5 第五章（七）searchDynamic 列清单）。
 *
 * <p>只暴露列表卡片所需字段与物主脱敏昵称/诚信分，绝不返回 Entity，
 * 也不含 owner 的联系方式与学号。
 */
public class ItemSummaryVO {

    private Long id;
    private String title;
    private Long categoryId;
    private String conditionLevel;
    private String tradeMode;
    private BigDecimal price;
    private String expectItem;
    private Integer allowSkill;
    private String campus;
    /** 列表卡片封面；与 detail 的首图口径一致。 */
    private String coverUrl;
    /** 当前仍在售（1 在售）。 */
    private Integer status;
    private String listingKind;
    private LocalDateTime urgentUntil;
    private String batchKey;
    /** 同批仍在售且未删除的可得余量；无批次时为 null。 */
    private Integer batchRemaining;
    private Integer viewCount;
    private LocalDateTime createTime;
    private String ownerName;
    private Integer ownerCredit;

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

    public Integer getAllowSkill() {
        return allowSkill;
    }

    public void setAllowSkill(Integer allowSkill) {
        this.allowSkill = allowSkill;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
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

    public Integer getBatchRemaining() {
        return batchRemaining;
    }

    public void setBatchRemaining(Integer batchRemaining) {
        this.batchRemaining = batchRemaining;
    }

    public Integer getViewCount() {
        return viewCount;
    }

    public void setViewCount(Integer viewCount) {
        this.viewCount = viewCount;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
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

    @Override
    public String toString() {
        return "ItemSummaryVO{" +
                "id=" + id + ", " +
                "title=" + title + ", " +
                "categoryId=" + categoryId + ", " +
                "conditionLevel=" + conditionLevel + ", " +
                "tradeMode=" + tradeMode + ", " +
                "price=" + price + ", " +
                "expectItem=" + expectItem + ", " +
                "allowSkill=" + allowSkill + ", " +
                "campus=" + campus + ", " +
                "coverUrl=" + coverUrl + ", " +
                "status=" + status + ", " +
                "listingKind=" + listingKind + ", " +
                "urgentUntil=" + urgentUntil + ", " +
                "batchKey=" + batchKey + ", " +
                "batchRemaining=" + batchRemaining + ", " +
                "viewCount=" + viewCount + ", " +
                "createTime=" + createTime + ", " +
                "ownerName=" + ownerName + ", " +
                "ownerCredit=" + ownerCredit +
                "};";
    }
}
