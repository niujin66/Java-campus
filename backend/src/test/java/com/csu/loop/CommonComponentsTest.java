package com.csu.loop;

import com.csu.loop.config.CreditRuleConfig;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.IdUtil;
import com.csu.loop.util.ImageUtil;
import com.csu.loop.util.MaskUtil;
import com.csu.loop.util.PasswordUtil;
import com.csu.loop.util.PdfUtil;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.util.SensitiveWordUtil;
import com.csu.loop.util.SortWhitelist;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公共组件验收测试（对齐 DDD V1.5 第三章与 M2 门槛）。
 */
class CommonComponentsTest {

    // ---------- 1. 统一返回与错误码 ----------

    @Test
    void dataSqlBcryptHashShouldMatch123456() {
        String dataSqlHash = "$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK";
        assertTrue(PasswordUtil.matches("123456", dataSqlHash));
        assertFalse(PasswordUtil.matches("wrong", dataSqlHash));
        assertTrue(PasswordUtil.matches("abc12345", PasswordUtil.encode("abc12345")));
        // BCrypt 强度因子必须是 10
        assertTrue(PasswordUtil.encode("whatever").matches("^\\$2[aby]\\$10\\$.{53}$"));
    }

    /**
     * 验收项 1：25 个 ErrorCode 的 HTTP 状态码映射逐条校验。
     * 期望值取自 DDD V1.5 第六章（一）公共契约与（五）完整错误码总表。
     */
    @Test
    void all25ErrorCodesShouldMapToExactHttpStatus() {
        Map<Integer, Integer> expectedHttpStatus = Map.ofEntries(
                Map.entry(0, 200),
                Map.entry(1001, 400), Map.entry(1002, 401), Map.entry(1003, 403),
                Map.entry(1004, 401), Map.entry(1005, 403),
                Map.entry(2001, 400), Map.entry(2002, 400), Map.entry(2003, 400),
                Map.entry(2004, 409), Map.entry(2005, 409), Map.entry(2006, 400),
                Map.entry(2007, 400), Map.entry(2008, 400), Map.entry(2009, 409),
                Map.entry(2010, 400), Map.entry(2011, 400), Map.entry(2012, 409),
                Map.entry(2013, 400), Map.entry(2014, 409), Map.entry(2015, 409),
                Map.entry(2016, 409), Map.entry(2017, 409),
                Map.entry(3001, 500), Map.entry(3002, 500)
        );

        ErrorCode[] values = ErrorCode.values();
        assertEquals(25, values.length, "ErrorCode 必须恰好 25 个状态码");
        assertEquals(expectedHttpStatus.size(), values.length);

        Set<Integer> seenCodes = new HashSet<>();
        for (ErrorCode ec : values) {
            Integer expected = expectedHttpStatus.get(ec.getCode());
            assertNotNull(expected, "出现设计文档之外的状态码: " + ec.getCode());
            assertEquals(expected.intValue(), ec.getHttpStatus(),
                    "状态码 " + ec.getCode() + " 的 HTTP 映射不正确");
            assertFalse(ec.getDefaultMsg() == null || ec.getDefaultMsg().isBlank(),
                    "状态码 " + ec.getCode() + " 缺少默认中文提示");
            assertTrue(seenCodes.add(ec.getCode()), "状态码重复: " + ec.getCode());
        }
        assertEquals(expectedHttpStatus.keySet(), seenCodes, "错误码集合与设计文档不一致");

        // 分组抽样：400 / 401 / 403 / 409 / 500 五档都不能串档
        Map<Integer, Set<Integer>> byStatus = new LinkedHashMap<>();
        for (ErrorCode ec : values) {
            byStatus.computeIfAbsent(ec.getHttpStatus(), k -> new HashSet<>()).add(ec.getCode());
        }
        assertEquals(Set.of(0), byStatus.get(200));
        assertEquals(Set.of(1001, 2001, 2002, 2003, 2006, 2007, 2008, 2010, 2011, 2013), byStatus.get(400));
        assertEquals(Set.of(1002, 1004), byStatus.get(401));
        assertEquals(Set.of(1003, 1005), byStatus.get(403));
        assertEquals(Set.of(2004, 2005, 2009, 2012, 2014, 2015, 2016, 2017), byStatus.get(409));
        assertEquals(Set.of(3001, 3002), byStatus.get(500));
    }

    // ---------- 2. 分页与排序白名单 ----------

    /** 验收项 2：SortWhitelist 拒绝未知排序字段（含注入串）。 */
    @Test
    void sortWhitelistShouldMapValidKeysAndRejectUnknownOrInjectedFields() {
        assertEquals("i.create_time DESC, i.id DESC", SortWhitelist.resolveItemSort("latest"));
        assertEquals("i.view_count DESC, i.id DESC", SortWhitelist.resolveItemSort("hot"));
        assertEquals("i.price ASC, i.id ASC", SortWhitelist.resolveItemSort("price_asc"));

        // 空值与首尾空白按 latest 兜底（trim 后仍必须命中白名单）
        assertEquals("i.create_time DESC, i.id DESC", SortWhitelist.resolveItemSort(null));
        assertEquals("i.create_time DESC, i.id DESC", SortWhitelist.resolveItemSort("   "));
        assertEquals("i.create_time DESC, i.id DESC", SortWhitelist.resolveItemSort(" latest "));
        // 大小写不做宽容，避免用变体绕过白名单
        assertThrows(BizException.class, () -> SortWhitelist.resolveItemSort("LATEST"));
        assertThrows(BizException.class, () -> SortWhitelist.resolveItemSort("Price_Asc"));

        String[] rejected = {
                "id; DROP TABLE item",
                "i.id",
                "(SELECT 1)",
                "latest,hot",
                "price_desc",
                "1=1",
                "name' OR '1'='1"
        };
        for (String bad : rejected) {
            BizException ex = assertThrows(BizException.class,
                    () -> SortWhitelist.resolveItemSort(bad), "必须拒绝排序字段: " + bad);
            assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        }
    }

    // ---------- 3. Redis 安全降级 ----------

    /** 可控的 Redis 模板桩：模拟 Redis 已停机（连接类操作全部抛异常）。 */
    private static StringRedisTemplate redisThatAlwaysFails() {
        return new StringRedisTemplate() {
            @Override
            public ValueOperations<String, String> opsForValue() {
                throw new IllegalStateException("Redis connection refused");
            }

            @Override
            public ZSetOperations<String, String> opsForZSet() {
                throw new IllegalStateException("Redis connection refused");
            }

            @Override
            public Boolean delete(String key) {
                throw new IllegalStateException("Redis connection refused");
            }

            @Override
            public Boolean expire(String key, Duration timeout) {
                throw new IllegalStateException("Redis connection refused");
            }

            @Override
            public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
                throw new IllegalStateException("Redis connection refused");
            }
        };
    }

    private static ObjectProvider<StringRedisTemplate> providerOf(StringRedisTemplate template) {
        return new StubObjectProvider(template, false);
    }

    /**
     * 手写 ObjectProvider 桩，避免依赖 Mockito 的 inline mock maker
     * （受限环境 / 关闭 agent 附加的 JVM 上无法初始化）。
     */
    private static final class StubObjectProvider implements ObjectProvider<StringRedisTemplate> {

        private final StringRedisTemplate template;
        private final boolean explode;

        private StubObjectProvider(StringRedisTemplate template, boolean explode) {
            this.template = template;
            this.explode = explode;
        }

        private StringRedisTemplate resolve() {
            if (explode) {
                throw new IllegalStateException("application context is closed");
            }
            return template;
        }

        @Override
        public StringRedisTemplate getObject() {
            return resolve();
        }

        @Override
        public StringRedisTemplate getObject(Object... args) {
            return resolve();
        }

        @Override
        public StringRedisTemplate getIfAvailable() {
            return resolve();
        }

        @Override
        public StringRedisTemplate getIfUnique() {
            return resolve();
        }
    }

    /** 验收项 3：Redis 停止时 SafeRedisHelper 的所有操作都不抛异常。 */
    @Test
    void safeRedisHelperShouldDegradeQuietlyWhenRedisStops() {
        SafeRedisHelper helper = new SafeRedisHelper(providerOf(redisThatAlwaysFails()));

        assertDoesNotThrow(() -> helper.setEx("verify:code:8204240101", "123456", 300));
        assertDoesNotThrow(() -> helper.zIncrByWithTtl("tag:user:1", "教材", 1.0, Duration.ofDays(30)));
        assertDoesNotThrow(() -> helper.delete("rec:user:1"));
        assertDoesNotThrow(() -> helper.getAndDelete("verify:code:8204240101"));

        // 读操作按语义返回安全默认值
        assertNull(helper.get("rec:user:1"));
        assertNull(helper.getAndDelete("verify:code:8204240101"));
        assertTrue(helper.zRevRange("hot:item:新校区", 0, 9).isEmpty());
    }

    @Test
    void safeRedisHelperShouldSurviveMissingTemplateAndFailingProvider() {
        // 场景 A：容器里根本没有 Redis 模板
        SafeRedisHelper noTemplate = new SafeRedisHelper(providerOf(null));
        assertDoesNotThrow(() -> noTemplate.setEx("k", "v", 60));
        assertNull(noTemplate.get("k"));
        assertTrue(noTemplate.zRevRange("k", 0, 1).isEmpty());

        // 场景 B：连 provider 取用本身都抛异常（例如上下文已关闭）
        SafeRedisHelper brokenProvider =
                new SafeRedisHelper(new StubObjectProvider(null, true));
        assertDoesNotThrow(() -> brokenProvider.setEx("k", "v", 60));
        assertDoesNotThrow(() -> brokenProvider.delete("k"));
        assertNull(brokenProvider.get("k"));
        assertTrue(brokenProvider.zRevRange("k", 0, 1).isEmpty());
    }

    /** 发码限流用的 Lua 脚本入口在 Redis 停机时同样只能返回 null，不能抛。 */
    @Test
    void safeRedisHelperEvalShouldDegradeWhenRedisStops() {
        RedisScript<Long> script = RedisScript.of("return 1", Long.class);

        SafeRedisHelper stopped = new SafeRedisHelper(providerOf(redisThatAlwaysFails()));
        assertDoesNotThrow(() -> stopped.eval(script, List.of("verify:code:8204240101"), "arg"));
        assertNull(stopped.eval(script, List.of("verify:code:8204240101"), "arg"),
                "停机时应返回 null 让调用方识别 Redis 不可用");

        assertNull(new SafeRedisHelper(providerOf(null)).eval(script, List.of("k")),
                "无模板时应返回 null");
        assertNull(new SafeRedisHelper(new StubObjectProvider(null, true)).eval(script, List.of("k")),
                "provider 取用失败时应返回 null");
    }

    // ---------- 4. 日期、脱敏、编号与业务常量 ----------

    @Test
    void dateMaskIdSensitiveAndCreditRulesShouldWork() {
        LocalDateTime futureValid = LocalDateTime.now(DateUtil.ZONE_SHANGHAI)
                .plusDays(1).withHour(14).withMinute(30).withSecond(0).withNano(0);
        assertTrue(DateUtil.isHalfHourBetween9And21(futureValid));
        assertTrue(DateUtil.isHalfHourBetween9And21(futureValid.withHour(9).withMinute(0)));
        assertTrue(DateUtil.isHalfHourBetween9And21(futureValid.withHour(21).withMinute(0)));
        // 非半小时刻度、超出 09:00~21:00、以及过去时间都必须拒绝
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withMinute(15)));
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withHour(22).withMinute(0)));
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withHour(21).withMinute(30)));
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withHour(8).withMinute(30)));
        assertFalse(DateUtil.isHalfHourBetween9And21(null));
        assertFalse(DateUtil.isHalfHourBetween9And21(
                LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusDays(1).withHour(10).withMinute(0)));

        // 7 天履约评价期限判定
        LocalDateTime base = LocalDateTime.of(2026, 11, 20, 10, 0);
        assertEquals(7, DateUtil.daysBetween(base, base.plusDays(7)));
        assertTrue(DateUtil.daysBetween(base, base.plusDays(7)) <= 7);
        assertTrue(DateUtil.daysBetween(base, base.plusDays(8)) > 7);

        assertEquals("192.168.1.*", MaskUtil.maskIp("192.168.1.56"));
        assertEquals("8204****01", MaskUtil.maskStudentNo("8204240101"));
        assertTrue(MaskUtil.maskIp("10.0.0.7").endsWith(".*"));

        assertTrue(IdUtil.orderNo().matches("\\d{14}"), "流转单号应为 yyyyMMdd + 6 位");
        assertTrue(IdUtil.certNo("CSU").matches("CSU\\d{12}"), "凭证号应为 CSU + yyyyMM + 6 位");
        assertTrue(IdUtil.certNo(null).startsWith("CSU"));
        assertEquals(36, IdUtil.uuid36().length());

        assertTrue(SensitiveWordUtil.contains("出售 代 考 服务"));
        assertFalse(SensitiveWordUtil.contains("九成新高等数学教材"));
        assertFalse(SensitiveWordUtil.contains(null));

        assertEquals(5, CreditRuleConfig.getDelta("finish"));
        assertEquals(-10, CreditRuleConfig.getDelta("no_show"));
    }

    @Test
    void imageUtilShouldRejectFakeImageAndCompressValidPng(@TempDir Path tempDir) throws Exception {
        byte[] fakeBytes = "not-a-real-image-content".getBytes(StandardCharsets.UTF_8);
        assertFalse(ImageUtil.verifyMagic(fakeBytes));
        assertThrows(BizException.class, () -> ImageUtil.extractSafeExt("hack.exe"));
        assertThrows(BizException.class, () -> ImageUtil.extractSafeExt("noext"));

        BufferedImage img = new BufferedImage(1600, 900, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        byte[] pngBytes = baos.toByteArray();
        assertTrue(ImageUtil.verifyMagic(pngBytes));

        Path outJpg = tempDir.resolve("out.jpg");
        ImageUtil.compressToJpg(pngBytes, 1200, outJpg);
        assertTrue(Files.exists(outJpg));
        BufferedImage compressed = ImageIO.read(outJpg.toFile());
        assertEquals(1200, compressed.getWidth());
    }

    // ---------- 5. PDF 中文无方框 ----------

    /**
     * 验收项 4：PdfUtil 导出中文无方框。
     *
     * <p>三重校验：
     * <ol>
     *   <li>结构合法（%PDF 魔数 + 合理体积）；</li>
     *   <li>字体对凭证全部中文<b>逐字</b>都有字形（{@code charExists}），缺失字形即方框；</li>
     *   <li>渲染后的 PDF 能被反向提取出原文中文，证明字体带 ToUnicode 映射而非乱码。</li>
     * </ol>
     */
    @Test
    void pdfUtilShouldRenderChineseWithoutTofuBoxes() throws Exception {
        PdfUtil.CertData data = new PdfUtil.CertData(
                "CSU202611000001",
                "瑞同学（校内认证）",
                "中南大学爱心社",
                "高等数学全套教材",
                4,
                "2026-11-29 15:30:00",
                "https://loop.csu.edu.cn/donations/verify?token=demo"
        );

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfUtil.renderDonationPdf(data, out);
        byte[] pdf = out.toByteArray();

        assertTrue(pdf.length > 1000, "PDF 体积异常，疑似渲染失败");
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

        // 逐字字形校验：真正决定会不会出现方框
        String allChinese = PdfUtil.CERT_TITLE
                + "中南蓝集实收核验凭证凭证编号捐赠人接收社团捐赠物品核验实收数量核验时间件册"
                + "扫码核验公开公益实收记录已自动脱敏个人隐私字段"
                + data.getDonorAlias() + data.getClubName() + data.getItemTitle();
        assertTrue(PdfUtil.supportsAllGlyphs(allChinese),
                "当前字体 " + PdfUtil.activeFontName() + " 缺少凭证所需汉字字形，导出会出现方框");
        System.out.println("[PdfUtil] 生效中文字体 = " + PdfUtil.activeFontName());

        // 反向提取：中文必须原样还原
        PdfReader reader = new PdfReader(pdf);
        try {
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(PdfTextExtractor.getTextFromPage(reader, page));
            }
            String extracted = text.toString();
            assertTrue(extracted.contains("公益捐赠电子凭证"), "未提取到标题中文，实际: " + extracted);
            assertTrue(extracted.contains("中南大学爱心社"), "未提取到社团中文，实际: " + extracted);
            assertTrue(extracted.contains("高等数学全套教材"), "未提取到物品中文，实际: " + extracted);
            assertTrue(extracted.contains("CSU202611000001"), "未提取到凭证编号");
        } finally {
            reader.close();
        }
    }
}
