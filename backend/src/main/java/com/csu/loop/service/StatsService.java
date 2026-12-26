package com.csu.loop.service;

import com.csu.loop.entity.StatDaily;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.StatsMapper;
import com.csu.loop.util.CsvUtil;
import com.csu.loop.vo.StatsViews.CampusStat;
import com.csu.loop.vo.StatsViews.CampusStats;
import com.csu.loop.vo.StatsViews.CategoryStat;
import com.csu.loop.vo.StatsViews.CategoryStats;
import com.csu.loop.vo.StatsViews.ClubDonationStat;
import com.csu.loop.vo.StatsViews.DonationStats;
import com.csu.loop.vo.StatsViews.DonationTotals;
import com.csu.loop.vo.StatsViews.Funnel;
import com.csu.loop.vo.StatsViews.FunnelCounts;
import com.csu.loop.vo.StatsViews.FunnelStep;
import com.csu.loop.vo.StatsViews.Overview;
import com.csu.loop.vo.StatsViews.TradeModeStat;
import com.csu.loop.vo.StatsViews.TradeModeStats;
import com.csu.loop.vo.StatsViews.Trend;
import com.csu.loop.vo.StatsViews.TrendPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * 页面 16「统计分析与数据看板」只读服务。
 *
 * <p>口径（对齐概要设计第三章（十一）与 DDL V1.5）：</p>
 * <ul>
 *   <li>发布按 {@code item.create_time}，完成按 {@code exchange_order.finish_time(status=3)}，
 *       捐赠按 {@code donation.audit_time(audit_status=1)}，违约按 {@code appoint_time + 24h}
 *       归属于超时认定日；</li>
 *   <li>总览、趋势、校区只读 {@code stat_daily}；趋势对区间内缺失日期逐日补 0；</li>
 *   <li>漏斗固定同一批当期创建且审核通过的物品，四阶去重且天然包含关系；</li>
 *   <li>导出 CSV 与趋势同口径（逐日一行 + 合计一行），带 UTF-8 BOM。</li>
 * </ul>
 */
@Service
public class StatsService {

    /** 允许的最大查询跨度（10 年），防止超长区间在内存中生成百万级日期点。 */
    public static final int MAX_RANGE_DAYS = 3660;

    public static final String ALL_CAMPUS = "全部校区";
    public static final String UNKNOWN_CAMPUS = "其他";
    public static final String STEP_LISTED = "审核上架";
    public static final String STEP_ORDERED = "收到意向/下单";
    public static final String STEP_APPOINTED = "预约面交";
    public static final String STEP_COMPLETED = "核销完成";

    private static final Logger log = LoggerFactory.getLogger(StatsService.class);
    private static final List<String> SETTLEMENT_ORDER = List.of("goods", "cash", "skill");

    private final StatsMapper stats;

    public StatsService(StatsMapper stats) {
        this.stats = stats;
    }

    public Overview overview(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        List<StatDaily> rows = readDaily(range, normalizeCampus(campus));
        long[] totals = sum(rows);
        LocalDateTime updatedAt = rows.stream()
                .map(StatDaily::getUpdateTime)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        return new Overview(totals[0], totals[1], totals[2], totals[3], updatedAt);
    }

    public Trend trend(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        return new Trend(trendPoints(range, normalizeCampus(campus)));
    }

    public Funnel funnel(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        FunnelCounts counts = read(() -> stats.funnelCounts(range.start(), range.end(), normalizeCampus(campus)));
        long listed = counts == null ? 0 : Math.max(0, counts.listedCount());
        long ordered = Math.min(listed, counts == null ? 0 : Math.max(0, counts.orderedCount()));
        long appointed = Math.min(ordered, counts == null ? 0 : Math.max(0, counts.appointedCount()));
        long completed = Math.min(appointed, counts == null ? 0 : Math.max(0, counts.completedCount()));
        if (counts != null && (counts.orderedCount() > listed || counts.appointedCount() > ordered
                || counts.completedCount() > appointed)) {
            log.warn("漏斗计数出现逆增长，已按上一阶封顶: {}", counts);
        }
        return new Funnel(List.of(
                new FunnelStep(STEP_LISTED, listed),
                new FunnelStep(STEP_ORDERED, ordered),
                new FunnelStep(STEP_APPOINTED, appointed),
                new FunnelStep(STEP_COMPLETED, completed)));
    }

    public CampusStats campusStats(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        List<StatDaily> rows = readDaily(range, normalizeCampus(campus));
        Map<String, long[]> byCampus = new TreeMap<>();
        for (StatDaily row : rows) {
            if (row == null) {
                continue;
            }
            String key = row.getCampus() == null || row.getCampus().isBlank() ? UNKNOWN_CAMPUS : row.getCampus();
            long[] values = byCampus.computeIfAbsent(key, ignored -> new long[4]);
            values[0] += positive(row.getItemCount());
            values[1] += positive(row.getCompletedOrderCount());
            values[2] += positive(row.getDonationCount());
            values[3] += positive(row.getBreachCount());
        }
        List<CampusStat> campuses = new ArrayList<>();
        byCampus.forEach((name, values) -> campuses.add(
                new CampusStat(name, values[0], values[1], values[2], values[3])));
        return new CampusStats(campuses);
    }

    public CategoryStats categoryStats(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        List<CategoryStat> categories = read(
                () -> stats.categoryDistribution(range.start(), range.end(), normalizeCampus(campus)));
        return new CategoryStats(categories == null ? List.of() : List.copyOf(categories));
    }

    public DonationStats donationStats(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        String campusFilter = normalizeCampus(campus);
        DonationTotals totals = read(
                () -> stats.approvedDonationTotals(range.start(), range.end(), campusFilter));
        long pending = read(() -> stats.countPendingDonations(range.start(), range.end(), campusFilter));
        long rejected = read(() -> stats.countRejectedDonations(range.start(), range.end(), campusFilter));
        List<ClubDonationStat> clubs = read(
                () -> stats.donationByClub(range.start(), range.end(), campusFilter));
        return new DonationStats(
                totals == null ? 0 : Math.max(0, totals.approvedCount()),
                totals == null ? 0 : Math.max(0, totals.receivedQty()),
                totals == null ? 0 : Math.max(0, totals.distributedQty()),
                Math.max(0, pending),
                Math.max(0, rejected),
                clubs == null ? List.of() : List.copyOf(clubs));
    }

    public TradeModeStats tradeModeStats(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        List<TradeModeStat> rows = read(
                () -> stats.tradeModeDistribution(range.start(), range.end(), normalizeCampus(campus)));
        Map<String, Long> modes = new LinkedHashMap<>();
        for (String settlement : SETTLEMENT_ORDER) {
            modes.put(settlement, 0L);
        }
        if (rows != null) {
            for (TradeModeStat row : rows) {
                if (row == null || row.settlement() == null || row.settlement().isBlank()) {
                    continue;
                }
                modes.put(row.settlement(), Math.max(0, row.orderCount()));
            }
        }
        List<TradeModeStat> result = new ArrayList<>();
        modes.forEach((settlement, count) -> result.add(new TradeModeStat(settlement, count)));
        return new TradeModeStats(List.copyOf(result));
    }

    /**
     * X05 导出 CSV：逐日一行（与趋势补零后的点一致，含“合计”一行），UTF-8 BOM。
     *
     * @return 可直接写给 HTTP 响应的字节数组
     */
    public byte[] exportCsv(LocalDate startDate, LocalDate endDate, String campus) {
        Range range = range(startDate, endDate);
        String campusFilter = normalizeCampus(campus);
        List<TrendPoint> points = trendPoints(range, campusFilter);
        String campusLabel = campusFilter == null ? ALL_CAMPUS : csvSafe(campusFilter);

        long[] totals = new long[4];
        List<List<String>> rows = new ArrayList<>();
        for (TrendPoint point : points) {
            rows.add(List.of(String.valueOf(point.date()), campusLabel,
                    String.valueOf(point.itemCount()), String.valueOf(point.completedOrderCount()),
                    String.valueOf(point.donationCount()), String.valueOf(point.breachCount())));
            totals[0] += point.itemCount();
            totals[1] += point.completedOrderCount();
            totals[2] += point.donationCount();
            totals[3] += point.breachCount();
        }
        rows.add(List.of("合计", campusLabel, String.valueOf(totals[0]), String.valueOf(totals[1]),
                String.valueOf(totals[2]), String.valueOf(totals[3])));

        List<String> headers = List.of("日期", "校区", "新增物品数", "完成交接数", "实收捐赠数", "违约单数");
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CsvUtil.writeCsv(headers, rows, out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "统计数据导出失败");
        }
    }

    /** 聚合任务调用：校验参数与取值，使任务与看板共享同一份参数契约。 */
    public static void validateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "开始日期和结束日期不能为空");
        }
        if (startDate.isAfter(endDate)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "开始日期不能晚于结束日期");
        }
        if (ChronoUnit.DAYS.between(startDate, endDate) > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.PARAM_ERROR, "统计区间不能超过 " + MAX_RANGE_DAYS + " 天");
        }
    }

    private List<TrendPoint> trendPoints(Range range, String campus) {
        List<StatDaily> rows = readDaily(range, campus);
        Map<LocalDate, long[]> byDate = new HashMap<>();
        for (StatDaily row : rows) {
            if (row == null || row.getStatDate() == null) {
                continue;
            }
            long[] values = byDate.computeIfAbsent(row.getStatDate(), ignored -> new long[4]);
            values[0] += positive(row.getItemCount());
            values[1] += positive(row.getCompletedOrderCount());
            values[2] += positive(row.getDonationCount());
            values[3] += positive(row.getBreachCount());
        }
        long days = ChronoUnit.DAYS.between(range.startDate(), range.endDate());
        List<TrendPoint> points = new ArrayList<>((int) Math.min(Integer.MAX_VALUE, days + 1));
        for (long i = 0; i <= days; i++) {
            LocalDate date = range.startDate().plusDays(i);
            long[] values = byDate.getOrDefault(date, new long[4]);
            points.add(new TrendPoint(date, values[0], values[1], values[2], values[3]));
        }
        return points;
    }

    private List<StatDaily> readDaily(Range range, String campus) {
        List<StatDaily> rows = read(
                () -> stats.selectDaily(range.startDate(), range.endDate(), campus));
        return rows == null ? List.of() : rows;
    }

    private static Range range(LocalDate startDate, LocalDate endDate) {
        validateRange(startDate, endDate);
        return new Range(startDate, endDate, startDate.atStartOfDay(), endDate.plusDays(1).atStartOfDay());
    }

    private static String normalizeCampus(String campus) {
        if (campus == null) {
            return null;
        }
        String trimmed = campus.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 30) {
            throw new BizException(ErrorCode.PARAM_ERROR, "校区名称过长");
        }
        return trimmed;
    }

    /** 明细聚合查询统一把数据源异常转换为 3002（看板依赖数据源不可用）。 */
    private <T> T read(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException ex) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "统计数据源暂不可用，请稍后重试");
        }
    }

    private static long[] sum(List<StatDaily> rows) {
        long[] totals = new long[4];
        for (StatDaily row : rows) {
            if (row == null) {
                continue;
            }
            totals[0] += positive(row.getItemCount());
            totals[1] += positive(row.getCompletedOrderCount());
            totals[2] += positive(row.getDonationCount());
            totals[3] += positive(row.getBreachCount());
        }
        return totals;
    }

    private static long positive(Integer value) {
        return value == null || value < 0 ? 0 : value;
    }

    /** CSV 单元格防公式注入：以 = + - @ 等开头的文本前置单引号，Excel 不会当公式执行。 */
    private static String csvSafe(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private record Range(LocalDate startDate, LocalDate endDate, LocalDateTime start, LocalDateTime end) {
    }
}
