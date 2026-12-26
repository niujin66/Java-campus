package com.csu.loop;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 站内消息与交易会话模块（B32～B34、X04、X08、X09）的 SQL 契约独立验收。
 *
 * <p>前面的 {@code NotifyApiTest} / {@code TradeConversationApiTest} 把 Mapper 全部 mock 掉，
 * SQL 文本从未进入 MyBatis 解析器。本类用真实 {@link XMLMapperBuilder} 解析
 * {@code src/main/resources/mapper/*.xml}，对<b>本阶段新增的每一条 statement</b> 断言：</p>
 * <ul>
 *   <li><b>归属条件在 SQL 里</b>：notify 的每条查询/更新都带 {@code user_id = ?}，
 *       越权不可能靠 Java 分支兜住（Java 分支可以被绕过，SQL 条件不会）；</li>
 *   <li><b>唯一键语义与 schema 一致</b>：会话复用走 {@code (item_id, initiator_id, owner_id)}、
 *       消息去重走 {@code (thread_id, sender_id, request_key)}；</li>
 *   <li><b>乐观锁是 CAS 形状</b>：版本推进 / 清空报价指针 / 回填成交单号都必须
 *       {@code SET version = ?} 且 {@code WHERE id = ? AND version = ?}；</li>
 *   <li><b>参数 100% 预编译</b>：动态 SQL 两个分支分别渲染，均不含 {@code ${}}、不含 {@code select *}。</li>
 * </ul>
 *
 * <p>另外提供负向对照，证明这些判定器真的有判别力（不是"永远通过"的空断言）。</p>
 */
class TradeConversationContractVerificationTest {

    private static final Path MAPPER_DIR = Paths.get("src", "main", "resources", "mapper");

    private static final String NOTIFY_NS = "com.csu.loop.mapper.NotifyMapper";
    private static final String THREAD_NS = "com.csu.loop.mapper.TradeThreadMapper";
    private static final String MESSAGE_NS = "com.csu.loop.mapper.TradeMessageMapper";

    /** 本阶段改动过的三份 XML（只允许改这三份，不允许新增 XML 文件） */
    private static final List<String> TOUCHED_XML =
            List.of("NotifyMapper.xml", "TradeThreadMapper.xml", "TradeMessageMapper.xml");

    // ------------------------------------------------------------------ 结构性约束

    @Test
    void noNewMapperXmlFileWasIntroducedAndTouchedFilesStayPrecompiledOnly() throws Exception {
        List<Path> xmls = mapperXmlFiles();
        assertEquals(20, xmls.size(), "合并 develop(含 Recommend/CreditModeration/ItemAudit)后应为 20 份 mapper XML，实际: " + xmls);

        for (String name : TOUCHED_XML) {
            Path xml = MAPPER_DIR.resolve(name);
            assertTrue(Files.exists(xml), "缺少 XML: " + xml);
            String text = Files.readString(xml, StandardCharsets.UTF_8);
            String flat = text.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);

            assertFalse(flat.contains("${"), name + " 出现了 ${} 文本拼接");
            assertFalse(flat.contains("select *") || flat.contains("select  *"), name + " 使用了 select *");
            assertTrue(flat.contains("#{"), name + " 没有任何 #{} 预编译参数");
        }
    }

    // ------------------------------------------------------------------ B32 / B33 / B34 / X04

    @Test
    void b32InboxQueryIsOwnershipScopedAndItsFiltersAreDynamic() throws Exception {
        Configuration configuration = parseAllMappers();

        // 分支一：不带筛选 —— 仍然只查本人收件箱，且必须按 create_time,id 倒序（对齐 idx_notify_user）
        Map<String, Object> noFilter = new HashMap<>();
        noFilter.put("userId", 7L);
        noFilter.put("notifyType", null);
        noFilter.put("isRead", null);
        String plain = flatSql(configuration, NOTIFY_NS + ".selectMyNotifies", noFilter);
        assertTrue(plain.contains("from `notify` where user_id = ?"), plain);
        // 列清单里当然有 notify_type，这里要断言的是"没有多出筛选条件"
        assertFalse(plain.contains("notify_type = ?"), "未传 type 时不应出现 notify_type 条件: " + plain);
        assertFalse(plain.contains("is_read = ?"), "未传 isRead 时不应出现 is_read 条件: " + plain);
        assertTrue(plain.endsWith("order by create_time desc, id desc"), plain);

        // 分支二：type + isRead 同时收窄 —— 条件全部走 ?
        Map<String, Object> filtered = new HashMap<>();
        filtered.put("userId", 7L);
        filtered.put("notifyType", "order");
        filtered.put("isRead", 0);
        String narrowed = flatSql(configuration, NOTIFY_NS + ".selectMyNotifies", filtered);
        assertTrue(narrowed.contains("user_id = ?"), narrowed);
        assertTrue(narrowed.contains("and notify_type = ?"), narrowed);
        assertTrue(narrowed.contains("and is_read = ?"), narrowed);
        assertTrue(narrowed.endsWith("order by create_time desc, id desc"), narrowed);
    }

    @Test
    void b33B34X04KeepOwnershipInsideTheStatement() throws Exception {
        Configuration configuration = parseAllMappers();

        // B33 单条已读：归属条件写在 WHERE 内 —— 影响行数 0 就是"非本人或不存在"
        String markRead = flatSql(configuration, NOTIFY_NS + ".markRead", Map.of("id", 31L, "userId", 7L));
        assertEquals("update `notify` set is_read = 1 where id = ? and user_id = ?", markRead);

        // B34 未读数：只统计本人未读
        String unread = flatSql(configuration, NOTIFY_NS + ".countUnread", Map.of("userId", 7L));
        assertTrue(unread.contains("count(id)"), unread);
        assertTrue(unread.contains("where user_id = ? and is_read = 0"), unread);

        // X04 全部已读：默认覆盖整个收件箱（且只更新未读行，避免无谓写放大）
        Map<String, Object> all = new HashMap<>();
        all.put("userId", 7L);
        all.put("notifyType", null);
        String readAll = flatSql(configuration, NOTIFY_NS + ".markAllRead", all);
        assertEquals("update `notify` set is_read = 1 where user_id = ? and is_read = 0", readAll);

        // X04 带 type：只收窄，不改变归属与未读条件
        Map<String, Object> typed = new HashMap<>();
        typed.put("userId", 7L);
        typed.put("notifyType", "credit");
        String readAllTyped = flatSql(configuration, NOTIFY_NS + ".markAllRead", typed);
        assertTrue(readAllTyped.contains("where user_id = ? and is_read = 0 and notify_type = ?"), readAllTyped);
    }

    // ------------------------------------------------------------------ X08

    @Test
    void x08SessionQueriesFollowTheSchemaUniqueKeyAndOrdering() throws Exception {
        Configuration configuration = parseAllMappers();

        // uk_trade_thread(item_id, initiator_id, owner_id)：会话复用必须按三元组精确命中
        String byKey = flatSql(configuration, THREAD_NS + ".selectByUniqueKey",
                Map.of("itemId", 101L, "initiatorId", 7L, "ownerId", 8L));
        assertTrue(byKey.contains("from `trade_thread` where item_id = ? and initiator_id = ? and owner_id = ?"), byKey);

        // 我参与的会话：两个方向都要命中，并按最近活跃倒序
        String mine = flatSql(configuration, THREAD_NS + ".selectMine", Map.of("userId", 7L));
        assertTrue(mine.contains("where initiator_id = ? or owner_id = ?"), mine);
        assertTrue(mine.endsWith("order by last_message_time desc, id desc"), mine);

        // 会话历史：thread_id 收窄 + id 倒序（前端渲染前反转）
        String history = flatSql(configuration, MESSAGE_NS + ".selectHistory", Map.of("threadId", 55L));
        assertTrue(history.contains("from `trade_message` where thread_id = ? order by id desc"), history);
        assertFalse(history.contains("limit"), "分页交给 PageHelper，SQL 里不应手写 limit: " + history);

        // 列表摘要：每个会话只取最近一条
        String latest = flatSql(configuration, MESSAGE_NS + ".selectLatestByThread", Map.of("threadId", 55L));
        assertTrue(latest.endsWith("where thread_id = ? order by id desc limit 1"), latest);
    }

    // ------------------------------------------------------------------ X09

    @Test
    void x09MessageDeduplicationMatchesTheFrozenUniqueKey() throws Exception {
        Configuration configuration = parseAllMappers();

        String byRequestKey = flatSql(configuration, MESSAGE_NS + ".selectByRequestKey",
                Map.of("threadId", 55L, "senderId", 7L, "requestKey", "k-1"));
        assertTrue(byRequestKey.contains(
                "where thread_id = ? and sender_id = ? and request_key = ?"), byRequestKey);
    }

    @Test
    void x09VersionBearingUpdatesAreAllCompareAndSwapShaped() throws Exception {
        Configuration configuration = parseAllMappers();
        List<String> problems = new ArrayList<>();

        Map<String, Object> quoteCas = new HashMap<>();
        quoteCas.put("id", 55L);
        quoteCas.put("expectedVersion", 0);
        quoteCas.put("targetVersion", 1);
        quoteCas.put("latestQuoteId", 900L);
        quoteCas.put("lastMessageTime", "2026-12-05 10:30:00");
        String quote = flatSql(configuration, THREAD_NS + ".updateQuotePointerConditionally", quoteCas);
        problems.addAll(casViolations(quote));
        assertTrue(quote.contains("latest_quote_id = ?"), quote);
        assertTrue(quote.contains("last_message_time = ?"), quote);

        Map<String, Object> clearCas = new HashMap<>();
        clearCas.put("id", 55L);
        clearCas.put("expectedVersion", 1);
        clearCas.put("targetVersion", 2);
        clearCas.put("lastMessageTime", "2026-12-05 10:30:00");
        String clear = flatSql(configuration, THREAD_NS + ".clearQuotePointerConditionally", clearCas);
        problems.addAll(casViolations(clear));
        // 旧报价行保留，只把会话上的当前报价指针清空
        assertTrue(clear.contains("latest_quote_id = null"), clear);

        Map<String, Object> orderCas = new HashMap<>();
        orderCas.put("id", 55L);
        orderCas.put("expectedVersion", 1);
        orderCas.put("targetVersion", 2);
        orderCas.put("orderId", 88L);
        orderCas.put("lastMessageTime", "2026-12-05 10:30:00");
        String accept = flatSql(configuration, THREAD_NS + ".updateOrderConditionally", orderCas);
        problems.addAll(casViolations(accept));
        assertTrue(accept.contains("order_id = ?"), accept);

        assertTrue(problems.isEmpty(), "X09 乐观锁 SQL 形状不合格:\n" + String.join("\n", problems));

        // 文本消息只刷新时间：绝不能顺手推进协商版本（否则前端按钮状态会莫名失效）
        String touch = flatSql(configuration, THREAD_NS + ".touchLastMessage",
                Map.of("id", 55L, "lastMessageTime", "2026-12-05 10:30:00"));
        assertEquals("update `trade_thread` set last_message_time = ? where id = ?", touch);
        assertFalse(touch.contains("version"), "touchLastMessage 不应触碰 version: " + touch);
    }

    // ------------------------------------------------------------------ 判定器的判别力

    @Test
    void theCasCheckerActuallyRejectsBrokenStatements() {
        // CAS 判定器：缺了 WHERE version = ? 的"乐观锁"必须被点名
        List<String> noGuard = casViolations("update `trade_thread` set version = ?, order_id = ? where id = ?");
        assertTrue(noGuard.stream().anyMatch(v -> v.contains("version = ?")), "未发现缺少版本守卫: " + noGuard);

        // 只在 SET 里改版本、WHERE 里不比版本（典型写错的乐观锁）
        List<String> oneSided = casViolations("update `trade_thread` set version = ? where id = ?");
        assertTrue(oneSided.stream().anyMatch(v -> v.contains("version = ?")), "未发现缺少版本守卫: " + oneSided);

        // 连 SET 都没改版本：应被点名两次（SET 与 WHERE 各一条）
        List<String> neither = casViolations("update `trade_thread` set order_id = ? where id = ? and version = ?");
        assertTrue(neither.stream().anyMatch(v -> v.contains("set version")), "未发现 SET 缺少版本推进: " + neither);

        // 正常形状必须通过（避免判定器过度严格导致误报）
        assertTrue(casViolations("update `trade_thread` set version = ?, order_id = ? where id = ? and version = ?")
                .isEmpty());
    }

    // ------------------------------------------------------------------ helpers

    private List<Path> mapperXmlFiles() throws Exception {
        assertTrue(Files.isDirectory(MAPPER_DIR), "未找到 mapper 目录: " + MAPPER_DIR.toAbsolutePath());
        try (var stream = Files.list(MAPPER_DIR)) {
            return stream.filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    /** 用 MyBatis 自己的 XMLMapperBuilder 解析全部 mapper XML（DTD 走内置 entity resolver，不联网）。 */
    private Configuration parseAllMappers() throws Exception {
        Configuration configuration = new Configuration();
        for (Path xml : mapperXmlFiles()) {
            try (InputStream in = Files.newInputStream(xml)) {
                new XMLMapperBuilder(in, configuration, xml.toString(), configuration.getSqlFragments()).parse();
            }
        }
        return configuration;
    }

    /** 用真实 MyBatis 渲染 statement（含 &lt;if&gt; 动态分支），返回压平小写的 SQL。 */
    private static String flatSql(Configuration configuration, String statementId, Map<String, Object> params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        BoundSql boundSql = statement.getBoundSql(new HashMap<>(params));
        String sql = boundSql.getSql();
        assertFalse(sql.contains("${"), statementId + " 含 ${} 拼接: " + sql);
        return sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** CAS 形状判定：一个带版本推进的 UPDATE 必须同时满足 SET version = ? 与 WHERE ... version = ?。 */
    static List<String> casViolations(String flatSql) {
        String sql = flatSql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        List<String> violations = new ArrayList<>();
        if (!sql.startsWith("update `trade_thread`")) {
            violations.add("不是 trade_thread 的 UPDATE: " + sql);
        }
        if (!sql.contains("set version = ?")) {
            violations.add("SET 缺少版本推进(set version = ?): " + sql);
        }
        if (!sql.contains("where id = ? and version = ?")) {
            violations.add("WHERE 缺少 id + 版本守卫(where id = ? and version = ?): " + sql);
        }
        return violations;
    }
}
