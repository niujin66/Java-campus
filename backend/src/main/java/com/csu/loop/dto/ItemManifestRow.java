package com.csu.loop.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * B03 批量发布 manifest 中的单行物品（{@code ItemPublishRequest.items[i]}）。
 *
 * <p>与 {@code ItemPublishRequest} 的分工：<b>逐件不同</b>的字段放在本类；
 * <b>整批共用</b>的校区 / 面交地点 / 可交接时段放在外层 manifest。
 *
 * <p>{@code imageCount} 是本行声明的图片张数，用于把 {@code files[]} 按行顺序切片，
 * 避免「第 2 件挂上第 1 件的图」这一类错位缺陷。
 */
public class ItemManifestRow {

    /** 物品标题，去空白后 4～40 字。 */
    private String title;
    /** 分类编号，必须是 is_show=1 的有效分类。 */
    private Long categoryId;
    /** 成色，如「九成新」。 */
    private String conditionLevel;
    /** exchange 换物 / consign 寄售。 */
    private String tradeMode;
    /** 希望换到的物品。 */
    private String expectItem;
    /** 寄售价（寄售必填且 > 0）。 */
    private BigDecimal price;
    /** 物品描述。 */
    private String description;
    /** 本行占用的图片张数，1～5。 */
    private Integer imageCount;
    /** offer 出物 / wanted 加急收。 */
    private String listingKind;
    /** 加急截止时刻；listingKind=wanted 时必填且须晚于当前时间。 */
    private LocalDateTime urgentUntil;
    /** 是否接受技能换物 0 否 / 1 是。 */
    private Integer allowSkill;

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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getImageCount() {
        return imageCount;
    }

    public void setImageCount(Integer imageCount) {
        this.imageCount = imageCount;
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

    public Integer getAllowSkill() {
        return allowSkill;
    }

    public void setAllowSkill(Integer allowSkill) {
        this.allowSkill = allowSkill;
    }

    @Override
    public String toString() {
        return "ItemManifestRow{" +
                "title=" + title + ", " +
                "categoryId=" + categoryId + ", " +
                "conditionLevel=" + conditionLevel + ", " +
                "tradeMode=" + tradeMode + ", " +
                "expectItem=" + expectItem + ", " +
                "price=" + price + ", " +
                "description=" + description + ", " +
                "imageCount=" + imageCount + ", " +
                "listingKind=" + listingKind + ", " +
                "urgentUntil=" + urgentUntil + ", " +
                "allowSkill=" + allowSkill +
                "};";
    }
}
