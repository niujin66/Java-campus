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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 独立验收（task-5）专用：不依赖 Spring 容器与数据库，直接用 MyBatis 真实解析
 * {@code src/main/resources/mapper/*.xml}，证明新增 SQL 能被 MyBatis 解析、
 * 且每个 Mapper 接口方法与 XML statement 一一对应（无未映射方法 / 无孤儿 statement）。
 *
 * <p>前序 OrderApiTest 全部把 Mapper 用 Mockito mock 掉，SQL 文本从未进入 MyBatis 解析器；
 * 本测试补上这一段证据。仅在 {@code mvnw test} 时运行，不触网、不连库。</p>
 */
class OrderContractVerificationTest {

    private static final Path MAPPER_DIR = Paths.get("src", "main", "resources", "mapper");

    private static final String ITEM_MAPPER_NS = "com.csu.loop.mapper.ItemMapper";
    private static final Pattern NAMESPACE = Pattern.compile("namespace\\s*=\\s*\"([^\"]+)\"");

    private List<Path> mapperXmlFiles() throws Exception {
        assertTrue(Files.isDirectory(MAPPER_DIR), "未找到 mapper 目录: " + MAPPER_DIR.toAbsolutePath());
        try (var stream = Files.list(MAPPER_DIR)) {
            List<Path> files = stream
                    .filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .sorted()
                    .collect(Collectors.toList());
            assertFalse(files.isEmpty(), "mapper 目录下没有任何 XML");
            return files;
        }
    }

    /** 用 MyBatis 自己的 XMLMapperBuilder 解析全部 mapper XML（DTD 走内置 entity resolver，不联网）。 */
    private Configuration parseAllMappers() throws Exception {
        Configuration configuration = new Configuration();
        for (Path xml : mapperXmlFiles()) {
            try (InputStream in = Files.newInputStream(xml)) {
                // parse() 内部会做 DTD 校验、sql 片段解析、statement 构建，并绑定 namespace 到接口
                new XMLMapperBuilder(in, configuration, xml.toString(), configuration.getSqlFragments()).parse();
            }
        }
        return configuration;
    }

    private static String namespaceOf(Path xml) throws Exception {
        String text = Files.readString(xml);
        Matcher matcher = NAMESPACE.matcher(text);
        assertTrue(matcher.find(), xml + " 缺少 namespace");
        return matcher.group(1);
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
    void allMapperXmlParseAndEveryInterfaceMethodIsBound() throws Exception {
        Configuration configuration = parseAllMappers();

        List<Path> xmls = mapperXmlFiles();
        assertEquals(20, xmls.size(), "合并 develop(含 Recommend/CreditModeration/ItemAudit)后预期 20 份 mapper XML，实际: " + xmls);

        List<String> problems = new ArrayList<>();
        for (Path xml : xmls) {
            String namespace = namespaceOf(xml);
            Class<?> mapper = Class.forName(namespace);
            assertTrue(mapper.isInterface(), namespace + " 不是接口");

            Set<String> methods = abstractMethodNames(mapper);
            assertFalse(methods.isEmpty(), namespace + " 没有任何抽象方法");

            // 接口方法 -> statement（缺失会在应用启动期抛 BindingException）
            for (String method : methods) {
                if (!configuration.hasStatement(namespace + "." + method)) {
                    problems.add("未映射方法(启动期 BindingException): " + namespace + "#" + method);
                }
            }
            // statement -> 接口方法（孤儿 statement 说明 XML 有死代码 / 方法名拼错）
            for (String id : new TreeSet<>(configuration.getMappedStatementNames())) {
                if (!id.startsWith(namespace + ".")) {
                    continue;
                }
                String simple = id.substring(namespace.length() + 1);
                if (!methods.contains(simple)) {
                    problems.add("孤儿 statement(无对应接口方法): " + id);
                }
            }
        }
        assertTrue(problems.isEmpty(), "Mapper XML 与接口绑定不一致:\n" + String.join("\n", problems));
    }

    @Test
    void itemMapperSelectByLockRefIsParseableAndSafe() throws Exception {
        Configuration configuration = parseAllMappers();
        String id = ITEM_MAPPER_NS + ".selectByLockRef";
        assertTrue(configuration.hasStatement(id), "缺少 statement: " + id);

        MappedStatement statement = configuration.getMappedStatement(id);
        BoundSql boundSql = statement.getBoundSql(Map.of("orderId", 42L));
        String raw = boundSql.getSql();
        assertNotNull(raw);
        System.out.println("[verify] ItemMapper.selectByLockRef 经 MyBatis 渲染 = " + raw);

        // 1) 参数全部走 #{} 预编译（1 个参数，且渲染为 ?）
        assertEquals(1, boundSql.getParameterMappings().size(),
                "selectByLockRef 应只有一个 #{} 参数，实际: " + boundSql.getParameterMappings());
        assertEquals("orderId", boundSql.getParameterMappings().get(0).getProperty());

        // 2~4) 注入 / select * / 归属条件 / 升序：复用同一个判定器（负向对照见下个用例）
        List<String> violations = selectByLockRefSafetyViolations(raw);
        assertTrue(violations.isEmpty(), "selectByLockRef SQL 安全校验不通过: " + violations + " | SQL=" + raw);

        // 5) resultMap 指向 Item 实体
        assertEquals(1, statement.getResultMaps().size());
        assertEquals("com.csu.loop.entity.Item", statement.getResultMaps().get(0).getType().getName());
    }

    /**
     * 负向对照：证明上面那个 SQL 安全判定器真的有判别力，
     * 而不是"无论输入什么都通过"的空断言。
     */
    @Test
    void sqlSafetyCheckerRejectsDeliberatelyBrokenSql() {
        String injection = "SELECT id, lock_kind FROM `item` WHERE lock_ref_id = ${orderId}";
        assertFalse(selectByLockRefSafetyViolations(injection).isEmpty(),
                "判定器未发现 ${} 拼接注入");

        String starSelect = "SELECT * FROM `item` WHERE lock_kind = 'order' AND lock_ref_id = ? ORDER BY id";
        assertTrue(selectByLockRefSafetyViolations(starSelect).stream().anyMatch(v -> v.contains("select *")),
                "判定器未发现 select *");

        String noOwnership = "SELECT id FROM `item` WHERE status = 2 ORDER BY id";
        List<String> missing = selectByLockRefSafetyViolations(noOwnership);
        assertTrue(missing.stream().anyMatch(v -> v.contains("lock_kind")), "判定器未发现缺少 lock_kind: " + missing);
        assertTrue(missing.stream().anyMatch(v -> v.contains("lock_ref_id")), "判定器未发现缺少 lock_ref_id: " + missing);

        String noOrderBy = "SELECT id FROM `item` WHERE lock_kind = 'order' AND lock_ref_id = ?";
        assertTrue(selectByLockRefSafetyViolations(noOrderBy).stream().anyMatch(v -> v.contains("ORDER BY id")),
                "判定器未发现缺少 ORDER BY id");

        // 参数被文本拼接进 SQL（占位符消失）
        String inlined = "SELECT id FROM `item` WHERE lock_kind = 'order' AND lock_ref_id = 42 ORDER BY id";
        assertTrue(selectByLockRefSafetyViolations(inlined).stream().anyMatch(v -> v.contains("拼接进 SQL")),
                "判定器未发现参数被拼进 SQL 文本");
    }
    @Test
    void ownershipScopedLockSqlCarryLockKindAndRefConditions() throws Exception {
        Configuration configuration = parseAllMappers();
        String ns = ITEM_MAPPER_NS;

        // lockItemByOrder：仅 status=1 且未被占用才可锁
        String lock = flatSql(configuration, ns + ".lockItemByOrder", Map.of("itemId", 7L, "orderId", 42L));
        assertTrue(lock.contains("set status = 2"), lock);
        assertTrue(lock.contains("lock_kind = 'order'"), lock);
        assertTrue(lock.contains("lock_ref_id = ?"), lock);
        assertTrue(lock.contains("where id = ? and status = 1"), lock);
        assertTrue(lock.contains("lock_kind is null"), lock);

        // unlockItemByOrder：契约要求 WHERE id=? AND status=2 AND lock_kind='order' AND lock_ref_id=?
        String unlock = flatSql(configuration, ns + ".unlockItemByOrder", Map.of("itemId", 7L, "orderId", 42L));
        assertTrue(unlock.contains("set status = 1"), unlock);
        assertTrue(unlock.contains("where id = ? and status = 2 and lock_kind = 'order' and lock_ref_id = ?"), unlock);
        assertFalse(unlock.contains("${"), unlock);

        // finishItemsByOrder：按归属批量核销，不带 itemId
        String finish = flatSql(configuration, ns + ".finishItemsByOrder", Map.of("orderId", 42L));
        assertTrue(finish.contains("set status = 3"), finish);
        assertTrue(finish.contains("where status = 2 and lock_kind = 'order' and lock_ref_id = ?"), finish);

        // 条件更新（并发幂等）必须是 CAS 形状
        Map<String, Object> statusParams = new HashMap<>();
        statusParams.put("id", 1L);
        statusParams.put("expectedStatus", 0);
        statusParams.put("targetStatus", 1);
        statusParams.put("closeReason", "x");
        statusParams.put("finishTime", null);
        String statusCas = flatSql(configuration,
                "com.csu.loop.mapper.ExchangeOrderMapper.updateStatusConditionally", statusParams);
        assertTrue(statusCas.contains("where id = ? and order_status = ?"), statusCas);
        String progressCas = flatSql(configuration, "com.csu.loop.mapper.ExchangeOrderMapper.updateServiceProgressConditionally",
                Map.of("id", 1L, "expectedProgress", 0, "targetProgress", 1));
        assertTrue(progressCas.contains("settlement = 'skill'"), progressCas);
        assertTrue(progressCas.contains("where id = ? and settlement = 'skill' and service_progress = ?"), progressCas);
    }

    /**
     * selectByLockRef 的 SQL 安全判定器：返回违规项列表（空 = 通过）。
     * 供正向用例与负向对照共用，保证判定器本身有判别力。
     */
    static List<String> selectByLockRefSafetyViolations(String rawSql) {
        String flat = rawSql.replaceAll("\\s+", " ").trim().toLowerCase();
        List<String> violations = new ArrayList<>();
        if (rawSql.contains("${")) {
            violations.add("含 ${} 文本拼接：" + rawSql);
        }
        if (flat.contains("select *")) {
            violations.add("使用了 select *");
        }
        if (!flat.contains("from `item`")) {
            violations.add("未查询 item 表");
        }
        if (!flat.contains("lock_kind = 'order'")) {
            violations.add("缺少 lock_kind = 'order' 归属条件");
        }
        if (!flat.contains("lock_ref_id = ?")) {
            violations.add("缺少 lock_ref_id = ? 归属条件或未走预编译占位符（参数可能被拼接进 SQL）");
        }
        if (!flat.contains("order by id")) {
            violations.add("缺少 ORDER BY id 升序");
        }
        if (flat.matches(".*lock_ref_id\\s*=\\s*\\d+.*")) {
            violations.add("参数被拼接进 SQL 文本（占位符消失）");
        }
        return violations;
    }

    /** 用真实 MyBatis 渲染 statement，返回压平小写的 SQL（参数已是占位符）。 */
    private static String flatSql(Configuration configuration, String statementId, Map<String, Object> params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        Map<String, Object> parameterObject = new HashMap<>(params); // Map.of 不允许 null 值（finishTime 可能为 null）
        BoundSql boundSql = statement.getBoundSql(parameterObject);
        String sql = boundSql.getSql();
        assertFalse(sql.contains("${"), statementId + " 含 ${} 拼接: " + sql);
        return sql.replaceAll("\\s+", " ").trim().toLowerCase();
    }
}
