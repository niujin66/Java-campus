package com.csu.loop.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * B27 检索出参：保持 PageResult 的 list/total/pages/page/pageSize 顶层结构，
 * 追加批次余量、空态同分类补位与清晰空态提示。
 */
public class ItemSearchResultVO extends PageResult<ItemSummaryVO> {

    /** 仅当请求携带 batchKey 时汇总同批次仍在售余量，否则为 null。 */
    private Integer batchRemaining;
    /** 主搜索 total=0 时的同分类补位（最多 4 件）；无 categoryId 时为空。 */
    private List<ItemSummaryVO> recommendations = new ArrayList<>();
    /** 无命中时的可展示文案；非空态为 null。 */
    private String emptyTip;

    public ItemSearchResultVO() {
    }

    public ItemSearchResultVO(List<ItemSummaryVO> list, long total, int pages, int page, int pageSize) {
        super(list, total, pages, page, pageSize);
    }

    public Integer getBatchRemaining() {
        return batchRemaining;
    }

    public void setBatchRemaining(Integer batchRemaining) {
        this.batchRemaining = batchRemaining;
    }

    public List<ItemSummaryVO> getRecommendations() {
        return recommendations;
    }

    public void setRecommendations(List<ItemSummaryVO> recommendations) {
        this.recommendations = recommendations;
    }

    public String getEmptyTip() {
        return emptyTip;
    }

    public void setEmptyTip(String emptyTip) {
        this.emptyTip = emptyTip;
    }
}
