package com.csu.loop.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 运营统计分析看板（页面 16：B35、B36、B37、X05 及校区/分类/捐赠/流转方式下钻接口）出参。
 *
 * <p>所有指标均为只读聚合结果：总览与趋势只读 {@code stat_daily} 预聚合表；
 * 分类、捐赠、流转方式与漏斗按选中日期区间回溯明细表，但都带时间边界，
 * 不允许看板请求对明细表做无边界全表实时 count。</p>
 */
public final class StatsViews {

    private StatsViews() {
    }

    /** B35 总览：区间内四项 KPI 之和，空区间四项均为 0。 */
    public record Overview(long itemCount, long completedOrderCount, long donationCount,
                           long breachCount, LocalDateTime updatedAt) {
    }

    /** B36 趋势单点：区间内缺失日期由服务层补 0。 */
    public record TrendPoint(LocalDate date, long itemCount, long completedOrderCount,
                             long donationCount, long breachCount) {
    }

    /** B36 趋势：points 覆盖 [startDate, endDate] 的连续日期。 */
    public record Trend(List<TrendPoint> points) {
    }

    /** B37 漏斗阶段。 */
    public record FunnelStep(String name, long count) {
    }

    /** B37 漏斗：固定追踪当期发布（审核通过）物品集合，阶段数严格单调不增。 */
    public record Funnel(List<FunnelStep> steps) {
    }

    /** 校区对比行：同一统计口径按校区拆分。 */
    public record CampusStat(String campus, long itemCount, long completedOrderCount,
                             long donationCount, long breachCount) {
    }

    /** 校区对比。 */
    public record CampusStats(List<CampusStat> campuses) {
    }

    /** 一级分类分布行（按 8 大一级分类汇总，未发布子类归入其一级分类）。 */
    public record CategoryStat(Long categoryId, String categoryName, long itemCount) {
    }

    /** 一级分类分布。 */
    public record CategoryStats(List<CategoryStat> categories) {
    }

    /** 捐赠社团维度行。 */
    public record ClubDonationStat(Long clubId, String clubName, long approvedCount,
                                   long receivedQty, long distributedQty) {
    }

    /** 捐赠统计：审核通过单数/实收件数/发放件数 + 待审与驳回 + 社团拆解。 */
    public record DonationStats(long approvedCount, long receivedQty, long distributedQty,
                                long pendingCount, long rejectedCount,
                                List<ClubDonationStat> clubs) {
    }

    /** 流转方式成交构成行（settlement：goods/cash/skill）。 */
    public record TradeModeStat(String settlement, long orderCount) {
    }

    /** 流转方式成交构成。 */
    public record TradeModeStats(List<TradeModeStat> modes) {
    }

    /** 聚合任务 Mapper 行：某校区某日的计数。 */
    public record CampusCount(String campus, long total) {
    }

    /** 漏斗 Mapper 行：同一发布批次向后追踪的四阶去重物品数。 */
    public record FunnelCounts(long listedCount, long orderedCount, long appointedCount,
                               long completedCount) {
    }

    /** 捐赠实收/发放数量 Mapper 行。 */
    public record DonationTotals(long approvedCount, long receivedQty, long distributedQty) {
    }
}
