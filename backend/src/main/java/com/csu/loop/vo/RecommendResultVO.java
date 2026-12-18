package com.csu.loop.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * B26 首页推荐出参。
 *
 * <p>顶层只暴露候选列表与降级标记；每条候选在列表卡片字段之上追加可解释理由
 * {@code reason}。控制器不返回物业主联系方式、学号或任何敏感字段。
 */
public class RecommendResultVO {

    /** 最多 12 条稳定候选；前端从其中取 4 张卡片并按偏移轮转。 */
    private List<RecommendItemVO> items = new ArrayList<>();

    /**
     * true 表示本次走 Redis 异常/MySQL 兜底路径；新用户无标签但 hot 正常取到内容时为 false。
     */
    private boolean degraded;

    public RecommendResultVO() {
    }

    public RecommendResultVO(List<RecommendItemVO> items, boolean degraded) {
        this.items = items == null ? new ArrayList<>() : items;
        this.degraded = degraded;
    }

    public List<RecommendItemVO> getItems() {
        return items;
    }

    public void setItems(List<RecommendItemVO> items) {
        this.items = items == null ? new ArrayList<>() : items;
    }

    public boolean isDegraded() {
        return degraded;
    }

    public void setDegraded(boolean degraded) {
        this.degraded = degraded;
    }

    /** 推荐卡片：复用检索列表字段，附加推荐理由。 */
    public static class RecommendItemVO extends ItemSummaryVO {

        private String reason;

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
