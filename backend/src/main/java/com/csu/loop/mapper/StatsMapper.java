package com.csu.loop.mapper;

import com.csu.loop.entity.StatDaily;
import com.csu.loop.vo.StatsViews.CampusCount;
import com.csu.loop.vo.StatsViews.CategoryStat;
import com.csu.loop.vo.StatsViews.ClubDonationStat;
import com.csu.loop.vo.StatsViews.DonationTotals;
import com.csu.loop.vo.StatsViews.FunnelCounts;
import com.csu.loop.vo.StatsViews.TradeModeStat;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 页面 16 统计分析与数据看板 Mapper。
 *
 * <p>总览/趋势/校区只读 {@code stat_daily}；其余查询均带日期区间（或由日期区间推导的边界）
 * 与可选校区条件，禁止无边界全表实时聚合。聚合 SQL 只允许使用 {@code #{}} 预编译参数。</p>
 */
public interface StatsMapper {

    /** 读取区间内按日、按校区存储的预聚合行（startDate/endDate 均为业务日期，闭区间）。 */
    List<StatDaily> selectDaily(@Param("startDate") LocalDate startDate,
                                @Param("endDate") LocalDate endDate,
                                @Param("campus") String campus);

    /** 01:00 聚合任务写入：uk_date_campus 冲突时幂等覆写四项计数与更新时间，绝不累加。 */
    int upsertDaily(StatDaily statDaily);

    /** 昨日起止时间内按发布校区聚合新增物品数。 */
    List<CampusCount> countItemsByCampus(@Param("start") LocalDateTime start,
                                         @Param("end") LocalDateTime end);

    /** 昨日起止时间内按物品校区聚合核销完成单数（order_status=3，finish_time 落入区间）。 */
    List<CampusCount> countCompletedOrdersByCampus(@Param("start") LocalDateTime start,
                                                  @Param("end") LocalDateTime end);

    /** 昨日起止时间内按物品校区聚合实收通过捐赠申请数（audit_status=1，audit_time 落入区间）。 */
    List<CampusCount> countApprovedDonationsByCampus(@Param("start") LocalDateTime start,
                                                    @Param("end") LocalDateTime end);

    /**
     * 昨日起止时间内按物品校区聚合违约单数（order_status=5）。
     *
     * <p>{@code exchange_order} 没有违约认定时间列，只有预约时间；超时关单任务（CloseOrderTask）
     * 的认定规则是「预约时间 + 24h 未核销」，因此业务日期按 {@code appoint_time + 24h} 归属，
     * 与关单规则同源。无预约时间的违约单不进入本统计。</p>
     */
    List<CampusCount> countBreachesByCampus(@Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end);

    /**
     * 当期发布（审核通过）物品集的四阶去重漏斗。
     *
     * <p>item 表没有审核结论/审核时间字段，审核通过时 ItemAuditService 会在同一事务内写入
     * {@code credit_log(reason_type='publish', ref_id=item.id)}；以这条积分流水作为上架事实，
     * 可避免把驳回（status=4）误算为已上架。漏斗只按当期 item_id 集合向后追踪流转单，不混入历史旧单。</p>
     */
    FunnelCounts funnelCounts(@Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end,
                              @Param("campus") String campus);

    /** 区间内发布的物品按 8 大一级分类分布（子类向上归并到一级分类）。 */
    List<CategoryStat> categoryDistribution(@Param("start") LocalDateTime start,
                                            @Param("end") LocalDateTime end,
                                            @Param("campus") String campus);

    /** 区间内实收通过捐赠的申请单数、实收件数、已发放件数。 */
    DonationTotals approvedDonationTotals(@Param("start") LocalDateTime start,
                                          @Param("end") LocalDateTime end,
                                          @Param("campus") String campus);

    /** 区间内申请且仍待审核的捐赠申请数。 */
    long countPendingDonations(@Param("start") LocalDateTime start,
                               @Param("end") LocalDateTime end,
                               @Param("campus") String campus);

    /** 区间内审核驳回的捐赠申请数。 */
    long countRejectedDonations(@Param("start") LocalDateTime start,
                                @Param("end") LocalDateTime end,
                                @Param("campus") String campus);

    /** 区间内实收通过捐赠按接收社团拆解。 */
    List<ClubDonationStat> donationByClub(@Param("start") LocalDateTime start,
                                          @Param("end") LocalDateTime end,
                                          @Param("campus") String campus);

    /** 区间内核销完成单按结算方式（goods/cash/skill）拆解。 */
    List<TradeModeStat> tradeModeDistribution(@Param("start") LocalDateTime start,
                                              @Param("end") LocalDateTime end,
                                              @Param("campus") String campus);
}
