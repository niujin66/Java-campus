package com.csu.loop.task;

import com.csu.loop.entity.StatDaily;
import com.csu.loop.mapper.StatsMapper;
import com.csu.loop.util.DateUtil;
import com.csu.loop.vo.StatsViews.CampusCount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 统计分析与数据看板：每日 01:00 按校区预聚合昨日业务数据写入 {@code stat_daily}。
 *
 * <p>口径与 {@link com.csu.loop.service.StatsService} 完全一致：</p>
 * <ol>
 *   <li>新增物品：{@code item.create_time} 落在昨日；</li>
 *   <li>核销完成：{@code exchange_order.order_status=3} 且 {@code finish_time} 落在昨日；</li>
 *   <li>实收通过捐赠：{@code donation.audit_status=1} 且 {@code audit_time} 落在昨日；</li>
 *   <li>违约单：{@code order_status=5}，业务时间按 {@code appoint_time + 24h} 归属（与 CloseOrderTask 同源）。</li>
 * </ol>
 *
 * <p><b>幂等</b>：写入使用 {@code stat_daily.uk_date_campus} 唯一键 + {@code ON DUPLICATE KEY UPDATE}
 * 覆写四项计数，不累加；同一日重跑任意次结果不变（仅 update_time 刷新）。</p>
 *
 * <p><b>失败处理</b>：四项源查询全部成功后才开始写入；任一查询异常则整轮放弃，
 * 不会用部分结果覆盖已有汇总，等待下次重跑或人工补跑。</p>
 */
@Component
public class StatsAggregateTask {

    private static final Logger log = LoggerFactory.getLogger(StatsAggregateTask.class);
    private static final String UNKNOWN_CAMPUS = "其他";

    private final StatsMapper stats;

    public StatsAggregateTask(StatsMapper stats) {
        this.stats = stats;
    }

    /** 每日 01:00（Asia/Shanghai）聚合昨日数据；主类已开启 {@code @EnableScheduling}。 */
    @Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Shanghai")
    public void aggregateYesterday() {
        // 每次触发独立计算目标日期，避免将“今天”固定为启动日。
        LocalDate target = LocalDate.now(DateUtil.ZONE_SHANGHAI).minusDays(1);
        try {
            int rows = aggregate(target);
            log.info("stat_daily 预聚合完成: statDate={}, campuses={}", target, rows);
        } catch (RuntimeException ex) {
            log.error("stat_daily 预聚合失败，本轮不覆盖既有汇总: statDate={}, err={}", target, ex.toString());
        }
    }

    /**
     * 聚合指定业务日（供定时回调与测试直接调用）。
     *
     * @return 实际尝试写入的校区行数
     */
    public int aggregate(LocalDate statDate) {
        if (statDate == null) {
            throw new IllegalArgumentException("statDate 不能为空");
        }
        LocalDateTime start = statDate.atStartOfDay();
        LocalDateTime end = statDate.plusDays(1).atStartOfDay();

        // 先全部读完再写：任一源失败都不产生部分覆盖。
        List<CampusCount> items = stats.countItemsByCampus(start, end);
        List<CampusCount> completedOrders = stats.countCompletedOrdersByCampus(start, end);
        List<CampusCount> donations = stats.countApprovedDonationsByCampus(start, end);
        List<CampusCount> breaches = stats.countBreachesByCampus(start, end);

        Map<String, long[]> byCampus = new TreeMap<>();
        merge(byCampus, items, 0);
        merge(byCampus, completedOrders, 1);
        merge(byCampus, donations, 2);
        merge(byCampus, breaches, 3);
        if (byCampus.isEmpty()) {
            return 0;
        }

        int rows = 0;
        for (Map.Entry<String, long[]> entry : byCampus.entrySet()) {
            StatDaily daily = new StatDaily();
            daily.setStatDate(statDate);
            daily.setCampus(entry.getKey());
            long[] values = entry.getValue();
            daily.setItemCount(toInt(values[0]));
            daily.setCompletedOrderCount(toInt(values[1]));
            daily.setDonationCount(toInt(values[2]));
            daily.setBreachCount(toInt(values[3]));
            stats.upsertDaily(daily);
            rows++;
        }
        return rows;
    }

    private static void merge(Map<String, long[]> target, List<CampusCount> source, int index) {
        if (source == null) {
            return;
        }
        for (CampusCount row : source) {
            if (row == null) {
                continue;
            }
            String campus = row.campus() == null || row.campus().isBlank() ? UNKNOWN_CAMPUS : row.campus();
            target.computeIfAbsent(campus, ignored -> new long[4])[index] += Math.max(0, row.total());
        }
    }

    private static int toInt(long value) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
    }
}
