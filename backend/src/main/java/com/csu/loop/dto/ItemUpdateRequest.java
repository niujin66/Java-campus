package com.csu.loop.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * B04 {@code POST /api/item/update} 入参。
 *
 * <p><b>白名单式可改字段</b>：title / categoryId / conditionLevel / tradeMode / expectItem / price /
 * campus / tradePlace / description / listingKind / urgentUntil / pickupFrom / pickupUntil / allowSkill，
 * 以及增量追加图片 {@code imageUrls}。
 *
 * <p>本类<b>刻意不含</b> ownerId / status / viewCount / createTime / batchKey / batchPos ——
 * 即使请求体里夹带这些字段，Jackson 忽略未知属性后也不可能被写库（见 ItemPublishApiTest 断言）。
 * 字段为 {@code null} 表示「本次不改该项」。
 */
public class ItemUpdateRequest {

    @NotNull(message = "缺少物品编号")
    private Long itemId;

    private String title;
    private Long categoryId;
    private String conditionLevel;
    /** exchange / consign。 */
    private String tradeMode;
    private String expectItem;
    private BigDecimal price;
    private String campus;
    private String tradePlace;
    private String description;
    /** offer / wanted。 */
    private String listingKind;
    private LocalDateTime urgentUntil;
    private LocalDateTime pickupFrom;
    private LocalDateTime pickupUntil;
    private Integer allowSkill;

    /** 增量追加的图片相对路径（必须形如 /upload/item/yyyyMM/xxx.jpg）。 */
    private List<String> imageUrls;

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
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

    public List<String> getImageUrls() {
        return imageUrls;
    }

    public void setImageUrls(List<String> imageUrls) {
        this.imageUrls = imageUrls;
    }
}
