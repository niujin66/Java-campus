package com.csu.loop;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 17 张表的 DDL ↔ Entity ↔ Mapper 接口 ↔ Mapper XML 四方一致性契约测试。
 *
 * <p>以 {@code classpath:sql/schema.sql} 为唯一真源（AGENTS.md 第 13 条），
 * 逐表逐列校验，防止手工维护实体时漏列、错类型、错驼峰或 XML 漏映射。
 */
class EntityMapperContractTest {

    private static final Pattern CREATE_TABLE =
            Pattern.compile("CREATE\\s+TABLE\\s+`(\\w+)`\\s*\\((.*?)\n\\)\\s*ENGINE", Pattern.DOTALL);
    private static final Pattern COLUMN =
            Pattern.compile("^\\s*`(\\w+)`\\s+([a-z]+)", Pattern.MULTILINE);
    private static final Pattern DDL_NOISE =
            Pattern.compile("^\\s*(PRIMARY|UNIQUE|KEY|CONSTRAINT|INDEX|FOREIGN)\\b");

    /** 金额类列必须用 BigDecimal，时间类列必须用 LocalDateTime/LocalDate，JSON 列必须是 String。 */
    private static Class<?> expectedJavaType(String sqlType) {
        return switch (sqlType) {
            case "decimal" -> BigDecimal.class;
            case "datetime", "timestamp" -> LocalDateTime.class;
            case "date" -> LocalDate.class;
            case "json", "varchar", "char", "text" -> String.class;
            case "int", "tinyint", "smallint", "bigint" -> Number.class;
            default -> null;
        };
    }

    private static String readResource(String path) throws Exception {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = EntityMapperContractTest.class.getClassLoader();
        }
        try (InputStream in = loader.getResourceAsStream(path)) {
            assertNotNull(in, "classpath 资源缺失: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 去掉 XML 注释，只对真正的 SQL 片段做安全扫描，避免注释里的示例文字造成误判。 */
    private static String stripXmlComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String camel(String snake) {
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') {
                upper = true;
                continue;
            }
            sb.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
        }
        return sb.toString();
    }

    private static String entityClassName(String table) {
        StringBuilder sb = new StringBuilder();
        for (String part : table.split("_")) {
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    /** 解析 DDL 得到 表名 -> (列名 -> SQL 类型) 的有序映射。 */
    private static Map<String, Map<String, String>> parseSchema(String ddl) {
        Map<String, Map<String, String>> tables = new LinkedHashMap<>();
        Matcher t = CREATE_TABLE.matcher(ddl);
        while (t.find()) {
            String table = t.group(1);
            Map<String, String> cols = new LinkedHashMap<>();
            for (String line : t.group(2).split("\n")) {
                if (DDL_NOISE.matcher(line).find()) {
                    continue;
                }
                Matcher c = COLUMN.matcher(line);
                if (c.find()) {
                    cols.put(c.group(1), c.group(2));
                }
            }
            tables.put(table, cols);
        }
        return tables;
    }

    @Test
    void schemaShouldDeclareExactly17Tables() throws Exception {
        Map<String, Map<String, String>> tables = parseSchema(readResource("sql/schema.sql"));
        assertEquals(17, tables.size(), "schema.sql 必须恰好 17 张表，实际: " + tables.keySet());
        List<String> expected = List.of(
                "user", "category", "item", "item_image", "skill", "exchange_order", "donation",
                "credit_log", "review", "notify", "report", "oper_log", "stat_daily",
                "activity", "activity_join", "trade_thread", "trade_message");
        assertEquals(expected, new ArrayList<>(tables.keySet()), "17 张表清单与设计文档不一致");
    }

    @Test
    void everyTableShouldHaveMatchingEntityWithAllColumns() throws Exception {
        Map<String, Map<String, String>> tables = parseSchema(readResource("sql/schema.sql"));
        List<String> problems = new ArrayList<>();

        for (Map.Entry<String, Map<String, String>> entry : tables.entrySet()) {
            String table = entry.getKey();
            Map<String, String> columns = entry.getValue();
            String className = entityClassName(table);

            Class<?> entity;
            try {
                entity = Class.forName("com.csu.loop.entity." + className);
            } catch (ClassNotFoundException ex) {
                problems.add("缺少实体类 com.csu.loop.entity." + className + "（表 " + table + "）");
                continue;
            }

            Map<String, Field> fields = new LinkedHashMap<>();
            for (Field f : entity.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) {
                    fields.put(f.getName(), f);
                }
            }

            for (Map.Entry<String, String> col : columns.entrySet()) {
                String prop = camel(col.getKey());
                Field field = fields.get(prop);
                if (field == null) {
                    problems.add(className + " 缺少列 " + col.getKey() + " 对应的属性 " + prop);
                    continue;
                }
                Class<?> expected = expectedJavaType(col.getValue());
                if (expected != null) {
                    Class<?> actual = field.getType();
                    boolean ok = expected == Number.class
                            ? Number.class.isAssignableFrom(boxed(actual))
                            : expected.equals(boxed(actual));
                    if (!ok) {
                        problems.add(className + "." + prop + " 类型为 " + actual.getSimpleName()
                                + "，但列 " + col.getKey() + " 是 " + col.getValue()
                                + "，应使用 " + expected.getSimpleName());
                    }
                }
                // getter / setter 必须手写齐全
                String cap = Character.toUpperCase(prop.charAt(0)) + prop.substring(1);
                if (!hasMethod(entity, "get" + cap)) {
                    problems.add(className + " 缺少 getter get" + cap + "()");
                }
                if (!hasMethod(entity, "set" + cap, field.getType())) {
                    problems.add(className + " 缺少 setter set" + cap + "(" + field.getType().getSimpleName() + ")");
                }
            }

            // 反向：实体不得多出 DDL 里没有的列
            for (String prop : fields.keySet()) {
                boolean known = columns.keySet().stream().anyMatch(c -> camel(c).equals(prop));
                if (!known) {
                    problems.add(className + " 多出 DDL 中不存在的属性 " + prop);
                }
            }

            if (!hasMethod(entity, "toString")) {
                problems.add(className + " 缺少 toString()");
            }
        }

        if (!problems.isEmpty()) {
            fail("实体与 schema.sql 不一致，共 " + problems.size() + " 处：\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    /** Entity 不得含业务逻辑：只允许字段 + 访问器 + toString（AGENTS.md 第 2 条）。 */
    @Test
    void entitiesMustNotContainBusinessLogic() throws Exception {
        Map<String, Map<String, String>> tables = parseSchema(readResource("sql/schema.sql"));
        Pattern allowed = Pattern.compile("^(get|set|is)[A-Z]\\w*|^toString$|^equals$|^hashCode$|^canEqual$");
        List<String> problems = new ArrayList<>();

        for (String table : tables.keySet()) {
            Class<?> entity = Class.forName("com.csu.loop.entity." + entityClassName(table));
            for (Method m : entity.getDeclaredMethods()) {
                if (m.isSynthetic() || Modifier.isStatic(m.getModifiers())) {
                    continue;
                }
                if (!allowed.matcher(m.getName()).matches()) {
                    problems.add(entity.getSimpleName() + "." + m.getName() + "() 疑似业务逻辑");
                }
                if (Modifier.isPublic(m.getModifiers()) && Modifier.isAbstract(m.getModifiers())) {
                    problems.add(entity.getSimpleName() + " 不应是抽象类型");
                }
            }
        }
        if (!problems.isEmpty()) {
            fail("Entity 层混入业务逻辑：\n  - " + String.join("\n  - ", problems));
        }
    }

    @Test
    void everyTableShouldHaveMapperInterfaceAndXmlWithExplicitResultMap() throws Exception {
        Map<String, Map<String, String>> tables = parseSchema(readResource("sql/schema.sql"));
        List<String> problems = new ArrayList<>();

        for (Map.Entry<String, Map<String, String>> entry : tables.entrySet()) {
            String table = entry.getKey();
            Map<String, String> columns = entry.getValue();
            String mapperName = entityClassName(table) + "Mapper";
            String entityFqn = "com.csu.loop.entity." + entityClassName(table);

            Class<?> mapper;
            try {
                mapper = Class.forName("com.csu.loop.mapper." + mapperName);
            } catch (ClassNotFoundException ex) {
                problems.add("缺少 Mapper 接口 com.csu.loop.mapper." + mapperName);
                continue;
            }
            assertTrue(mapper.isInterface(), mapperName + " 必须是接口");
            for (String required : List.of("selectById", "insert", "updateById")) {
                boolean found = false;
                for (Method m : mapper.getDeclaredMethods()) {
                    if (m.getName().equals(required)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    problems.add(mapperName + " 缺少方法 " + required);
                }
            }

            String xml = readResource("mapper/" + mapperName + ".xml");
            if (!xml.contains("namespace=\"com.csu.loop.mapper." + mapperName + "\"")) {
                problems.add(mapperName + ".xml namespace 不正确");
            }
            if (!xml.contains(entityFqn)) {
                problems.add(mapperName + ".xml 未引用实体 " + entityFqn);
            }
            int rmStart = xml.indexOf("<resultMap");
            int rmEnd = xml.indexOf("</resultMap>");
            if (rmStart < 0 || rmEnd < 0) {
                problems.add(mapperName + ".xml 缺少显式 resultMap");
            } else {
                String resultMap = xml.substring(rmStart, rmEnd);
                for (String column : columns.keySet()) {
                    if (!resultMap.contains("column=\"" + column + "\"")) {
                        problems.add(mapperName + ".xml resultMap 漏映射列 " + column);
                    }
                }
            }
            // 禁止 select * 与非白名单 ${}（只看真实 SQL，忽略注释）
            String sql = stripXmlComments(xml);
            if (Pattern.compile("(?i)select\\s+\\*").matcher(sql).find()) {
                problems.add(mapperName + ".xml 出现 select *");
            }
            Matcher dyn = Pattern.compile("\\$\\{([^}]*)\\}").matcher(sql);
            while (dyn.find()) {
                if (!"orderBySql".equals(dyn.group(1).trim())) {
                    problems.add(mapperName + ".xml 出现非白名单动态参数 ${" + dyn.group(1) + "}");
                }
            }
            if (sql.contains("${") && !sql.contains("${orderBySql}")) {
                problems.add(mapperName + ".xml 存在无法识别的 ${} 用法");
            }
        }

        if (!problems.isEmpty()) {
            fail("Mapper 接口/XML 与 schema.sql 不一致，共 " + problems.size() + " 处：\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    /** ${orderBySql} 只允许出现在 ItemMapper.xml，且必须由 SortWhitelist 白名单产出。 */
    @Test
    void orderBySqlMustBeWhitelistedAndOnlyInItemMapper() throws Exception {
        Map<String, Map<String, String>> tables = parseSchema(readResource("sql/schema.sql"));
        for (String table : tables.keySet()) {
            String mapperName = entityClassName(table) + "Mapper";
            String sql = stripXmlComments(readResource("mapper/" + mapperName + ".xml"));
            boolean usesOrderBy = sql.contains("${orderBySql}");
            if (usesOrderBy) {
                assertEquals("ItemMapper", mapperName, "只有 ItemMapper 允许使用 ${orderBySql}");
                assertTrue(sql.contains("ORDER BY ${orderBySql}"), "orderBySql 必须用于 ORDER BY");
            }
        }
        // ItemMapper 必须真的用上白名单取用口
        String itemSql = stripXmlComments(readResource("mapper/ItemMapper.xml"));
        assertTrue(itemSql.contains("id=\"searchDynamic\""), "ItemMapper.xml 缺少 searchDynamic");
        assertTrue(itemSql.contains("ORDER BY ${orderBySql}"), "searchDynamic 应通过 ${orderBySql} 接白名单排序");
        assertFalse(itemSql.contains("${orderBySql}, i.id"),
                "二级排序键应内置于 SortWhitelist 片段，不应在 XML 里二次硬编码");
    }

    private static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == double.class) {
            return Double.class;
        }
        if (type == short.class) {
            return Short.class;
        }
        if (type == byte.class) {
            return Byte.class;
        }
        if (type == float.class) {
            return Float.class;
        }
        return Character.class;
    }

    private static boolean hasMethod(Class<?> type, String name, Class<?>... params) {
        for (Method m : type.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != params.length) {
                continue;
            }
            Class<?>[] actual = m.getParameterTypes();
            boolean same = true;
            for (int i = 0; i < params.length; i++) {
                if (!actual[i].equals(params[i])) {
                    same = false;
                    break;
                }
            }
            if (same) {
                return true;
            }
        }
        return false;
    }
}
