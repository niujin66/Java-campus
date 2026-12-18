package com.csu.loop.dto;

import com.csu.loop.util.SortWhitelist;

/**
 * 物品检索筛选入参（对齐 DDD V1.5 第五章（七）searchDynamic 与 B27 GET /api/item/search）。
 *
 * <p>排序不直接透传 SQL：唯一的取用口是 {@link #resolvedOrderBySql()}，
 * 它必须经 {@link SortWhitelist} 白名单校验，未命中直接抛 1001 参数错误。
 */
public class ItemSearchQuery extends PageQuery {

    /** 校区精确匹配。 */
    private String campus;
    /** 分类编号。 */
    private Long categoryId;
    /** exchange / consign。 */
    private String tradeMode;
    /** 是否接受技能换物 0/1。 */
    private Integer allowSkill;
    /** offer 出物 / wanted 加急收。 */
    private String listingKind;
    /** 仅看尚未过期的加急物品；false/null 不追加该条件。 */
    private Boolean urgent;
    /** 成色精确筛选（可选，沿用发布页的成色取值）。 */
    private String conditionLevel;
    /** 批量发布时的批次标识；传入后额外汇总同批次仍在售的余量。 */
    private String batchKey;
    /** 标题/描述模糊关键字。 */
    private String keyword;
    /** 排序键，仅接受 latest / hot / price_asc，空值按 latest。 */
    private String sort;

    /**
     * 唯一合法的排序片段取用口：白名单外一律抛 1001，杜绝 ORDER BY 注入。
     */
    public String resolvedOrderBySql() {
        return SortWhitelist.resolveItemSort(sort);
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getTradeMode() {
        return tradeMode;
    }

    public void setTradeMode(String tradeMode) {
        this.tradeMode = tradeMode;
    }

    public Integer getAllowSkill() {
        return allowSkill;
    }

    public void setAllowSkill(Integer allowSkill) {
        this.allowSkill = allowSkill;
    }

    public String getListingKind() {
        return listingKind;
    }

    public void setListingKind(String listingKind) {
        this.listingKind = listingKind;
    }

    public Boolean getUrgent() {
        return urgent;
    }

    public void setUrgent(Boolean urgent) {
        this.urgent = urgent;
    }

    public String getConditionLevel() {
        return conditionLevel;
    }

    public void setConditionLevel(String conditionLevel) {
        this.conditionLevel = conditionLevel;
    }

    public String getBatchKey() {
        return batchKey;
    }

    public void setBatchKey(String batchKey) {
        this.batchKey = batchKey;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public String getSort() {
        return sort;
    }

    public void setSort(String sort) {
        this.sort = sort;
    }
}
