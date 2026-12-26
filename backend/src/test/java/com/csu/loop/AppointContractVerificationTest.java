package com.csu.loop;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 预约面交与扫码核销（B29／B30／B31）SQL 契约独立验收：不依赖 Spring 容器与数据库，
 * 直接用 MyBatis 真实解析 {@code src/main/resources/mapper/*.xml}，证明新增的三条 statement
 * 能被解析、参数 100% 走 {@code #{}} 预编译、且关键并发/幂等条件确实出现在渲染后的 SQL 里。
 *
 * <p>前序 {@code AppointApiTest} 把 Mapper 全部 mock 掉，SQL 文本从未进入 MyBatis 解析器；
 * 本测试补上这段证据（与一期 {@code OrderContractVerificationTest} 同一手法）。</p>
 */
class AppointContractVerificationTest {

    private static final Path MAPPER_DIR = Paths.get("src", "main", "resources", "mapper");
    private static final String ORDER_NS = "com.csu.loop.mapper.ExchangeOrderMapper";

    private Configuration parseAllMappers() throws Exception {
        assertTrue(Files.isDirectory(MAPPER_DIR), "未找到 mapper 目录: " + MAPPER_DIR.toAbsolutePath());
        Configuration configuration = new Configuration();
        try (var stream = Files.list(MAPPER_DIR)) {
            List<Path> files = stream
                    .filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .sorted()
                    .collect(Collectors.toList());
            assertEquals(20, files.size(), "合并 develop(含 Recommend/CreditModeration/ItemAudit)后应为 20 份 mapper XML: " + files);
            for (Path xml : files) {
                try (InputStream in = Files.newInputStream(xml)) {
                    new XMLMapperBuilder(in, configuration, xml.toString(), configuration.getSqlFragments()).parse();
                }
            }
        }
        return configuration;
    }

    /** 用真实 MyBatis 渲染 statement，返回压平小写的 SQL（参数已是 ? 占位符）。 */
    private static String rendered(Configuration configuration, String statementId, Map<String, Object> params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        BoundSql boundSql = statement.getBoundSql(new HashMap<>(params));
        String sql = boundSql.getSql();
        assertNotNull(sql);
        assertFalse(sql.contains("${"), statementId + " 含 ${} 文本拼接: " + sql);
        return sql.replaceAll("\\s+", " ").trim().toLowerCase();
    }

    private static Set<String> abstractMethodNames(Class<?> mapper) {
        Set<String> names = new TreeSet<>();
        for (Method method : mapper.getDeclaredMethods()) {
            if (Modifier.isAbstract(method.getModifiers()) && !method.isSynthetic()) {
                names.add(method.getName());
            }
        }
        return names;
    }

    @Test
    void everyExchangeOrderMapperMethodIsBoundToAStatement() throws Exception {
        Configuration configuration = parseAllMappers();
        Set<String> methods = abstractMethodNames(Class.forName(ORDER_NS));
        assertTrue(methods.contains("updateAppointConditionally"));
        assertTrue(methods.contains("selectByVerifyCode"));
        assertTrue(methods.contains("selectOverduePendingMeetOrders"));

        List<String> problems = new ArrayList<>();
        for (String method : methods) {
            if (!configuration.hasStatement(ORDER_NS + "." + method)) {
                problems.add("未映射方法(启动期 BindingException): " + method);
            }
        }
        for (String id : new TreeSet<>(configuration.getMappedStatementNames())) {
            if (id.startsWith(ORDER_NS + ".") && !methods.contains(id.substring(ORDER_NS.length() + 1))) {
                problems.add("孤儿 statement: " + id);
            }
        }
        assertTrue(problems.isEmpty(), "ExchangeOrderMapper 接口与 XML 不一致:\n" + String.join("\n", problems));
    }

    @Test
    void appointCasCarriesStatusAndVersionInOneConditionalUpdate() throws Exception {
        Configuration configuration = parseAllMappers();
        Map<String, Object> params = new HashMap<>();
        params.put("id", 88L);
        params.put("expectedStatus", 1);
        params.put("targetStatus", 2);
        params.put("expectedVersion", 0);
        params.put("targetVersion", 1);
        params.put("appointTime", LocalDateTime.of(2026, 12, 6, 18, 0));
        params.put("appointPlace", "图书馆正门");
        params.put("verifyCode", "0123456789abcdef0123456789abcdef");
        params.put("verifyExpiresAt", LocalDateTime.of(2026, 12, 7, 18, 0));

        String sql = rendered(configuration, ORDER_NS + ".updateAppointConditionally", params);
        System.out.println("[verify] ExchangeOrderMapper.updateAppointConditionally = " + sql);

        List<String> violations = appointCasViolations(sql);
        assertTrue(violations.isEmpty(), "预约 CAS 契约不通过: " + violations + " | SQL=" + sql);

        // 九个参数全部走预编译占位符（SET 6 + WHERE 3，无拼接）
        MappedStatement statement = configuration.getMappedStatement(ORDER_NS + ".updateAppointConditionally");
        assertEquals(9, statement.getBoundSql(new HashMap<>(params)).getParameterMappings().size(),
                "updateAppointConditionally 应有 9 个 #{} 参数（SET 6 + WHERE 3）");
    }

    @Test
    void overdueScanFiltersOnlyPendingMeetOrdersWithPrecompiledLimit() throws Exception {
        Configuration configuration = parseAllMappers();
        Map<String, Object> params = new HashMap<>();
        params.put("deadline", LocalDateTime.of(2026, 12, 5, 18, 0));
        params.put("pendingStatus", 2);
        params.put("limit", 200);

        String sql = rendered(configuration, ORDER_NS + ".selectOverduePendingMeetOrders", params);
        System.out.println("[verify] ExchangeOrderMapper.selectOverduePendingMeetOrders = " + sql);

        assertFalse(sql.contains("select *"), "禁止 select *: " + sql);
        assertTrue(sql.contains("from `exchange_order`"), sql);
        assertTrue(sql.contains("where order_status = ? and appoint_time is not null and appoint_time < ?"), sql);
        assertTrue(sql.contains("order by appoint_time, id"), "超时扫描需稳定顺序: " + sql);
        assertTrue(sql.contains("limit ?"), "限流必须走预编译占位符: " + sql);
        assertFalse(sql.matches(".*limit\\s+\\d+.*"), "LIMIT 不得写死或拼进 SQL 文本: " + sql);
    }

    @Test
    void verifyLookupAndStatusCasArePrecompiledAndIdempotent() throws Exception {
        Configuration configuration = parseAllMappers();

        String lookup = rendered(configuration, ORDER_NS + ".selectByVerifyCode",
                Map.of("verifyCode", "0123456789abcdef0123456789abcdef"));
        assertFalse(lookup.contains("select *"), lookup);
        assertTrue(lookup.contains("where verify_code = ?"), lookup);
        assertTrue(lookup.endsWith("limit 1"), "令牌唯一，取一行即可: " + lookup);

        Map<String, Object> statusParams = new HashMap<>();
        statusParams.put("id", 88L);
        statusParams.put("expectedStatus", 2);
        statusParams.put("targetStatus", 3);
        statusParams.put("closeReason", null);
        statusParams.put("finishTime", LocalDateTime.of(2026, 12, 6, 18, 5));
        String statusCas = rendered(configuration, ORDER_NS + ".updateStatusConditionally", statusParams);
        assertTrue(statusCas.contains("where id = ? and order_status = ?"),
                "核销与超时关单都依赖该幂等条件: " + statusCas);
    }

    /**
     * 预约 CAS 的判定器：返回违规项列表（空 = 通过）。供正向用例与负向对照共用，
     * 保证判定器本身有判别力，而不是「无论输入什么都通过」的空断言。
     */
    static List<String> appointCasViolations(String rawSql) {
        String flat = rawSql.replaceAll("\\s+", " ").trim().toLowerCase();
        List<String> violations = new ArrayList<>();
        if (rawSql.contains("${")) {
            violations.add("含 ${} 文本拼接");
        }
        if (flat.contains("select *")) {
            violations.add("使用了 select *");
        }
        if (!flat.contains("set appoint_time = ?")) {
            violations.add("未以占位符写入 appoint_time");
        }
        if (!flat.contains("appoint_version = ?")) {
            violations.add("未轮换 appoint_version");
        }
        if (!flat.contains("verify_code = ?")) {
            violations.add("未覆写 verify_code（改约后旧码不会失效）");
        }
        if (!flat.contains("verify_expires_at = ?")) {
            violations.add("未写入 verify_expires_at");
        }
        if (!flat.contains("where id = ? and order_status = ? and appoint_version = ?")) {
            violations.add("CAS 条件不完整（须同时带 order_status 与 appoint_version，防并发覆盖）");
        }
        return violations;
    }

    /** 负向对照：证明上面的判定器真的会拒绝被破坏的 SQL。 */
    @Test
    void appointCasCheckerRejectsDeliberatelyBrokenSql() {
        String missingVersionGuard = "update `exchange_order` set appoint_time = ?, appoint_place = ?, "
                + "appoint_version = ?, verify_code = ?, verify_expires_at = ?, order_status = ? "
                + "where id = ? and order_status = ?";
        assertTrue(appointCasViolations(missingVersionGuard).stream()
                        .anyMatch(v -> v.contains("CAS 条件不完整")),
                "判定器未发现缺少 appoint_version 条件（并发改约会互相静默覆盖）");

        String noRotation = "update `exchange_order` set appoint_time = ?, appoint_place = ?, "
                + "appoint_version = ?, verify_expires_at = ?, order_status = ? "
                + "where id = ? and order_status = ? and appoint_version = ?";
        assertTrue(appointCasViolations(noRotation).stream().anyMatch(v -> v.contains("verify_code")),
                "判定器未发现未轮换 verify_code（旧码不会失效）");

        String injection = "update `exchange_order` set appoint_time = ?, appoint_place = ?, "
                + "appoint_version = ?, verify_code = ?, verify_expires_at = ?, order_status = ? "
                + "where id = ${id} and order_status = ? and appoint_version = ?";
        assertTrue(appointCasViolations(injection).stream().anyMatch(v -> v.contains("${}")),
                "判定器未发现 ${} 注入");
    }
}
