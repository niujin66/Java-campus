package com.csu.loop;

import com.csu.loop.entity.StatDaily;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 页面 16 统计 SQL 契约独立验收：不启动 Spring、不连数据库，用 MyBatis 真实解析
 * {@code StatsMapper.xml}，验证参数全预编译、预聚合读取边界、聚合时间口径和漏斗同批追踪。
 */
class StatsContractVerificationTest {

    private static final Path MAPPER_DIR = Paths.get("src", "main", "resources", "mapper");
    private static final String NS = "com.csu.loop.mapper.StatsMapper";
    private static final LocalDate START = LocalDate.of(2026, 12, 20);
    private static final LocalDate END = LocalDate.of(2026, 12, 22);
    private static final LocalDateTime START_AT = START.atStartOfDay();
    private static final LocalDateTime END_AT = END.plusDays(1).atStartOfDay();

    @Test
    void upsertIsOverwriteNotAccumulationAndKeepsParameterBinding() throws Exception {
        Configuration configuration = parseAllMappers();
        StatDaily row = new StatDaily();
        row.setStatDate(START);
        row.setCampus("新校区");
        row.setItemCount(3);
        row.setCompletedOrderCount(2);
        row.setDonationCount(1);
        row.setBreachCount(1);

        MappedStatement statement = configuration.getMappedStatement(NS + ".upsertDaily");
        BoundSql boundSql = statement.getBoundSql(row);
        String sql = flatSql(boundSql);

        assertTrue(sql.contains("insert into `stat_daily`"), sql);
        assertTrue(sql.contains("on duplicate key update"), sql);
        assertTrue(sql.contains("item_count = ?"), sql);
        assertTrue(sql.contains("completed_order_count = ?"), sql);
        assertTrue(sql.contains("donation_count = ?"), sql);
        assertTrue(sql.contains("breach_count = ?"), sql);
        assertTrue(sql.contains("update_time = current_timestamp"), sql);
        assertFalse(sql.matches(".*item_count\\s*=\\s*item_count\\s*\\+.*"), "重跑不能累加: " + sql);
        assertFalse(sql.contains("${"), "禁止 ${} 拼接: " + sql);
        assertEquals(10, boundSql.getParameterMappings().size(), "6 个插入值 + 4 个覆写值");
    }

    @Test
    void overviewAndTrendReadOnlyPreAggregatedStatDaily() throws Exception {
        String sql = flatSql(parseAllMappers(), NS + ".selectDaily",
                Map.of("startDate", START, "endDate", END, "campus", "新校区"));
        assertTrue(sql.contains("from `stat_daily`"), sql);
        assertTrue(sql.contains("stat_date >= ?"), sql);
        assertTrue(sql.contains("stat_date <= ?"), sql);
        assertTrue(sql.contains("campus = ?"), sql);
        assertTrue(sql.contains("order by stat_date asc, id asc"), sql);
        assertFalse(sql.contains("from `item`"), "总览/趋势不得回查明细表: " + sql);
        assertFalse(sql.contains("exchange_order"), "总览/趋势不得回查明细表: " + sql);
        assertFalse(sql.contains("`donation`"), "总览/趋势不得回查明细表: " + sql);
        assertFalse(sql.contains("${"), sql);
    }

    @Test
    void dailyAggregationUsesTheAgreedBusinessDateColumns() throws Exception {
        Configuration configuration = parseAllMappers();

        String items = flatSql(configuration, NS + ".countItemsByCampus", window());
        assertTrue(items.contains("from `item` i"), items);
        assertTrue(items.contains("i.create_time >= ?"), items);
        assertTrue(items.contains("i.create_time < ?"), items);
        assertTrue(items.contains("group by coalesce(i.campus, '其他')"), items);

        String orders = flatSql(configuration, NS + ".countCompletedOrdersByCampus", window());
        assertTrue(orders.contains("o.order_status = 3"), orders);
        assertTrue(orders.contains("o.finish_time >= ?"), orders);
        assertTrue(orders.contains("o.finish_time < ?"), orders);
        assertTrue(orders.contains("inner join `item` i on i.id = o.item_id"), orders);

        String donations = flatSql(configuration, NS + ".countApprovedDonationsByCampus", window());
        assertTrue(donations.contains("d.audit_status = 1"), donations);
        assertTrue(donations.contains("d.audit_time >= ?"), donations);
        assertTrue(donations.contains("d.audit_time < ?"), donations);
        assertTrue(donations.contains("inner join `item` i on i.id = d.item_id"), donations);

        String breaches = flatSql(configuration, NS + ".countBreachesByCampus", window());
        assertTrue(breaches.contains("o.order_status = 5"), breaches);
        assertTrue(breaches.contains("o.appoint_time is not null"), breaches);
        assertTrue(breaches.contains("o.appoint_time >= date_sub(?, interval 24 hour)"), breaches);
        assertTrue(breaches.contains("o.appoint_time < date_sub(?, interval 24 hour)"), breaches);
    }

    @Test
    void funnelTracksOneApprovedCohortAndUsesNestedDistinctStages() throws Exception {
        Configuration configuration = parseAllMappers();
        Map<String, Object> params = new HashMap<>();
        params.put("start", START_AT);
        params.put("end", END_AT);
        params.put("campus", "新校区");
        String sql = flatSql(configuration, NS + ".funnelCounts", params);

        assertTrue(sql.contains("inner join `credit_log` c on c.ref_id = i.id and c.reason_type = 'publish'"), sql);
        assertTrue(sql.contains("left join `exchange_order` o on o.item_id = i.id"), sql);
        assertTrue(sql.contains("count(distinct i.id) as listed_count"), sql);
        assertTrue(sql.contains("as ordered_count"), sql);
        assertTrue(sql.contains("as appointed_count"), sql);
        assertTrue(sql.contains("as completed_count"), sql);
        assertTrue(sql.contains("o.order_status = 3"), sql);
        assertTrue(sql.contains("i.create_time >= ?"), sql);
        assertTrue(sql.contains("i.campus = ?"), sql);
        assertFalse(sql.matches(".*from\\s+`exchange_order`\\s+o\\s+where.*"),
                "漏斗必须先限定当期物品集合，不能直接按订单时间统计: " + sql);
        assertFalse(sql.contains("${"), sql);
    }

    @Test
    void drilldownQueriesAreDateBoundedAndParameterized() throws Exception {
        Configuration configuration = parseAllMappers();
        Map<String, Object> params = new HashMap<>();
        params.put("start", START_AT);
        params.put("end", END_AT);
        params.put("campus", "新校区");

        String category = flatSql(configuration, NS + ".categoryDistribution", params);
        assertTrue(category.contains("from `category` root"), category);
        assertTrue(category.contains("root.parent_id = 0"), category);
        assertTrue(category.contains("i.create_time >= ?"), category);
        assertTrue(category.contains("i.campus = ?"), category);
        assertTrue(category.contains("order by root.sort_no asc, root.id asc"), category);

        String total = flatSql(configuration, NS + ".approvedDonationTotals", params);
        assertTrue(total.contains("d.audit_status = 1"), total);
        assertTrue(total.contains("d.audit_time >= ?"), total);
        assertTrue(total.contains("coalesce(sum(d.received_qty), 0)"), total);
        assertTrue(total.contains("i.campus = ?"), total);

        String pending = flatSql(configuration, NS + ".countPendingDonations", params);
        assertTrue(pending.contains("d.audit_status = 0"), pending);
        assertTrue(pending.contains("d.create_time >= ?"), pending);
        assertTrue(pending.contains("i.campus = ?"), pending);

        String rejected = flatSql(configuration, NS + ".countRejectedDonations", params);
        assertTrue(rejected.contains("d.audit_status = 2"), rejected);
        assertTrue(rejected.contains("d.audit_time >= ?"), rejected);

        String club = flatSql(configuration, NS + ".donationByClub", params);
        assertTrue(club.contains("inner join `user` u on u.id = d.club_id"), club);
        assertTrue(club.contains("d.audit_time >= ?"), club);
        assertTrue(club.contains("group by d.club_id, u.real_name"), club);

        String trade = flatSql(configuration, NS + ".tradeModeDistribution", params);
        assertTrue(trade.contains("o.settlement"), trade);
        assertTrue(trade.contains("o.order_status = 3"), trade);
        assertTrue(trade.contains("o.finish_time >= ?"), trade);
        assertTrue(trade.contains("i.campus = ?"), trade);
        for (String sql : List.of(category, total, pending, rejected, club, trade)) {
            assertFalse(sql.contains("${"), "禁止 ${} 拼接: " + sql);
        }
    }

    private static Map<String, Object> window() {
        Map<String, Object> params = new HashMap<>();
        params.put("start", START_AT);
        params.put("end", END_AT);
        return params;
    }

    private static String flatSql(BoundSql boundSql) {
        String sql = boundSql.getSql();
        return sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static String flatSql(Configuration configuration, String statementId, Object params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        BoundSql boundSql = statement.getBoundSql(params);
        String sql = flatSql(boundSql);
        assertFalse(sql.contains("${"), statementId + " 含 ${} 拼接: " + sql);
        return sql;
    }

    private static Configuration parseAllMappers() throws Exception {
        assertTrue(Files.isDirectory(MAPPER_DIR), "未找到 mapper 目录: " + MAPPER_DIR.toAbsolutePath());
        Configuration configuration = new Configuration();
        try (var stream = Files.list(MAPPER_DIR)) {
            List<Path> files = stream.filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .sorted().collect(Collectors.toList());
            assertFalse(files.isEmpty(), "mapper 目录下没有任何 XML");
            for (Path xml : files) {
                try (InputStream in = Files.newInputStream(xml)) {
                    new XMLMapperBuilder(in, configuration, xml.toString(), configuration.getSqlFragments()).parse();
                }
            }
        }
        return configuration;
    }
}
