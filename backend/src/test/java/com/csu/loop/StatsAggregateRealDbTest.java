package com.csu.loop;

import com.csu.loop.task.StatsAggregateTask;
import com.csu.loop.util.DateUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Date;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 真库验收：01:00 stat_daily 聚合任务对同一业务日重跑时只覆盖、不翻倍。
 *
 * <p>需要环境变量 {@code DB_PASS}（与 {@code ItemPublishApiTest} 内嵌的
 * {@code ItemPublishRealDbTest} 相同约定）；未设置时整类自动跳过，
 * {@code mvn test} 在无库环境仍全绿。启用后连接当前 {@code spring.datasource} 指向的库，
 * 对“昨日”执行两轮聚合，比较两轮后同一批 stat_daily 行的主键与四项计数。</p>
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASS", matches = ".+")
class StatsAggregateRealDbTest {

    @Autowired
    private StatsAggregateTask task;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void rerunningAggregateForSameDayKeepsRowsAndCountsStable() {
        LocalDate yesterday = LocalDate.now(DateUtil.ZONE_SHANGHAI).minusDays(1);

        int firstRows = task.aggregate(yesterday);
        Map<String, Row> first = snapshot(yesterday);
        if (firstRows > 0) {
            assertEquals(firstRows, first.size(), "每个校区只应有一行 stat_daily");
        }

        int secondRows = task.aggregate(yesterday);
        Map<String, Row> second = snapshot(yesterday);

        assertEquals(firstRows, secondRows, "同一天重跑，写入的校区行数应一致");
        assertEquals(first.keySet(), second.keySet(), "同一天重跑，不得新增或丢失校区行");
        for (String campus : first.keySet()) {
            Row a = first.get(campus);
            Row b = second.get(campus);
            assertEquals(a.id(), b.id(), "重跑应更新原行而不是插入新行: " + campus);
            assertArrayEquals(a.counts(), b.counts(),
                    "重跑后四项计数必须不变（不能累加）: " + campus);
        }

        assertMatchesIndependentSourceCheck(yesterday, first);
    }

    /** 独立于 Mapper 的 JDBC 复核：逐校区核对昨日四项业务来源计数。 */
    private void assertMatchesIndependentSourceCheck(LocalDate day, Map<String, Row> actual) {
        String start = day.atStartOfDay().toString().replace('T', ' ');
        String end = day.plusDays(1).atStartOfDay().toString().replace('T', ' ');
        Map<String, long[]> expected = new LinkedHashMap<>();
        // 物品：create_time
        jdbc.query(
                "SELECT COALESCE(i.campus, '其他') AS campus, COUNT(*) AS n FROM `item` i "
                        + "WHERE i.create_time >= ? AND i.create_time < ? "
                        + "GROUP BY COALESCE(i.campus, '其他')",
                rs -> {
                    expected.computeIfAbsent(rs.getString("campus"), ignored -> new long[4])[0] = rs.getLong("n");
                }, start, end);
        // 完结单：finish_time + order_status=3
        jdbc.query(
                "SELECT COALESCE(i.campus, '其他') AS campus, COUNT(*) AS n FROM `exchange_order` o "
                        + "INNER JOIN `item` i ON i.id = o.item_id "
                        + "WHERE o.order_status = 3 AND o.finish_time >= ? AND o.finish_time < ? "
                        + "GROUP BY COALESCE(i.campus, '其他')",
                rs -> {
                    expected.computeIfAbsent(rs.getString("campus"), ignored -> new long[4])[1] = rs.getLong("n");
                }, start, end);
        // 实收捐赠：audit_time + audit_status=1
        jdbc.query(
                "SELECT COALESCE(i.campus, '其他') AS campus, COUNT(*) AS n FROM `donation` d "
                        + "INNER JOIN `item` i ON i.id = d.item_id "
                        + "WHERE d.audit_status = 1 AND d.audit_time >= ? AND d.audit_time < ? "
                        + "GROUP BY COALESCE(i.campus, '其他')",
                rs -> {
                    expected.computeIfAbsent(rs.getString("campus"), ignored -> new long[4])[2] = rs.getLong("n");
                }, start, end);
        // 违约：appoint_time + 24h 落在业务日，等价于 appoint_time 落在 [start-24h, end-24h)
        LocalDate previous = day.minusDays(1);
        String appointStart = previous.atStartOfDay().toString().replace('T', ' ');
        String appointEnd = day.atStartOfDay().toString().replace('T', ' ');
        jdbc.query(
                "SELECT COALESCE(i.campus, '其他') AS campus, COUNT(*) AS n FROM `exchange_order` o "
                        + "INNER JOIN `item` i ON i.id = o.item_id "
                        + "WHERE o.order_status = 5 AND o.appoint_time IS NOT NULL "
                        + "AND o.appoint_time >= ? AND o.appoint_time < ? "
                        + "GROUP BY COALESCE(i.campus, '其他')",
                rs -> {
                    expected.computeIfAbsent(rs.getString("campus"), ignored -> new long[4])[3] = rs.getLong("n");
                }, appointStart, appointEnd);

        for (Map.Entry<String, long[]> entry : expected.entrySet()) {
            Row row = actual.get(entry.getKey());
            if (row == null) {
                assertEquals(0, sum(entry.getValue()),
                        "有业务来源但未写入 stat_daily 的校区: " + entry.getKey());
                continue;
            }
            assertArrayEquals(entry.getValue(), row.counts(),
                    "stat_daily 与独立来源计数不一致: " + entry.getKey());
        }
    }

    private Map<String, Row> snapshot(LocalDate day) {
        List<Row> rows = jdbc.query(
                "SELECT id, campus, item_count, completed_order_count, donation_count, breach_count "
                        + "FROM `stat_daily` WHERE stat_date = ? ORDER BY campus",
                (rs, rowNum) -> new Row(
                        rs.getLong("id"),
                        rs.getString("campus"),
                        new long[]{rs.getLong("item_count"), rs.getLong("completed_order_count"),
                                rs.getLong("donation_count"), rs.getLong("breach_count")}),
                Date.valueOf(day));
        Map<String, Row> byCampus = new LinkedHashMap<>();
        rows.forEach(row -> byCampus.put(row.campus(), row));
        return byCampus;
    }

    private static long sum(long[] values) {
        long total = 0;
        for (long value : values) {
            total += value;
        }
        return total;
    }

    private record Row(long id, String campus, long[] counts) {
    }
}
