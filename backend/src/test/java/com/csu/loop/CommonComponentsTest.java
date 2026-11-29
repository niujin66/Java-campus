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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommonComponentsTest {

    @Test
    void dataSqlBcryptHashShouldMatch123456() {
        String dataSqlHash = "$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK";
        assertTrue(PasswordUtil.matches("123456", dataSqlHash));
        assertFalse(PasswordUtil.matches("wrong", dataSqlHash));
        assertTrue(PasswordUtil.matches("abc12345", PasswordUtil.encode("abc12345")));
    }

    @Test
    void errorCodesShouldContainAll25EntriesAndMappings() {
        assertEquals(25, ErrorCode.values().length);
        assertEquals(401, ErrorCode.UNAUTHORIZED.getHttpStatus());
        assertEquals(403, ErrorCode.FORBIDDEN.getHttpStatus());
        assertEquals(409, ErrorCode.ITEM_LOCKED.getHttpStatus());
        assertEquals(409, ErrorCode.VERSION_CONFLICT.getHttpStatus());
        assertEquals(400, ErrorCode.IMAGE_EXCEEDED.getHttpStatus());
    }

    @Test
    void sortWhitelistShouldMapValidKeysAndRejectSqlInjection() {
        assertEquals("i.create_time DESC, i.id DESC", SortWhitelist.resolveItemSort("latest"));
        assertEquals("i.view_count DESC, i.id DESC", SortWhitelist.resolveItemSort("hot"));
        assertEquals("i.price ASC, i.id ASC", SortWhitelist.resolveItemSort("price_asc"));
        assertThrows(BizException.class, () -> SortWhitelist.resolveItemSort("id; DROP TABLE item"));
    }

    @Test
    void dateMaskIdSensitiveAndCreditRulesShouldWork() {
        LocalDateTime futureValid = LocalDateTime.now(DateUtil.ZONE_SHANGHAI)
                .plusDays(1).withHour(14).withMinute(30).withSecond(0).withNano(0);
        assertTrue(DateUtil.isHalfHourBetween9And21(futureValid));
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withHour(22).withMinute(0)));
        assertFalse(DateUtil.isHalfHourBetween9And21(futureValid.withMinute(15)));

        assertEquals("192.168.1.*", MaskUtil.maskIp("192.168.1.56"));
        assertEquals("8204****01", MaskUtil.maskStudentNo("8204240101"));
        assertTrue(IdUtil.orderNo().matches("\\d{14}"));
        assertTrue(IdUtil.certNo("CSU").matches("CSU\\d{12}"));

        assertTrue(SensitiveWordUtil.contains("出售 代 考 服务"));
        assertFalse(SensitiveWordUtil.contains("九成新高等数学教材"));

        assertEquals(5, CreditRuleConfig.getDelta("finish"));
        assertEquals(-10, CreditRuleConfig.getDelta("no_show"));
    }

    @Test
    void imageUtilShouldRejectFakeImageAndCompressValidPng(@TempDir Path tempDir) throws Exception {
        byte[] fakeBytes = "not-a-real-image-content".getBytes(StandardCharsets.UTF_8);
        assertFalse(ImageUtil.verifyMagic(fakeBytes));
        assertThrows(BizException.class, () -> ImageUtil.extractSafeExt("hack.exe"));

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

    @Test
    void pdfUtilShouldRenderChineseDonationCertificateWithQr() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfUtil.CertData data = new PdfUtil.CertData(
                "CSU202611000001",
                "瑞同学（校内认证）",
                "中南大学爱心社",
                "高等数学全套教材",
                4,
                "2026-11-29 15:30:00",
                "https://loop.csu.edu.cn/donations/verify?token=demo"
        );
        PdfUtil.renderDonationPdf(data, out);
        byte[] pdf = out.toByteArray();
        assertTrue(pdf.length > 1000);
        String header = new String(pdf, 0, 4, StandardCharsets.US_ASCII);
        assertEquals("%PDF", header);
    }

    @Test
    @SuppressWarnings("unchecked")
    void safeRedisHelperShouldDegradeQuietlyWhenRedisThrows() {
        StringRedisTemplate broken = mock(StringRedisTemplate.class);
        when(broken.opsForValue()).thenThrow(new RuntimeException("Redis down"));
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(broken);

        SafeRedisHelper helper = new SafeRedisHelper(provider);
        assertDoesNotThrow(() -> helper.setEx("k", "v", 60));
        assertNull(helper.get("k"));
    }
}
