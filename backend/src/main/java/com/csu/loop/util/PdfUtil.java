package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.itextpdf.text.Document;
import com.itextpdf.text.Element;
import com.itextpdf.text.Font;
import com.itextpdf.text.Image;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.BaseFont;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * 捐赠电子凭证中文 PDF 渲染工具（对齐 DDD V1.5 第三章（七）：加载思源黑体/宋体渲染中文）。
 *
 * <p>字体解析顺序（命中即用，全部失败才降级）：
 * <ol>
 *   <li>显式配置：系统属性 {@code -Dcampusloop.pdf.font=...} 或环境变量 {@code CAMPUSLOOP_PDF_FONT}
 *       （支持 {@code classpath:fonts/xxx.otf} 与绝对路径，TTC 用 {@code xxx.ttc,0} 指定字面）；</li>
 *   <li>随包字体：{@code src/main/resources/fonts/} 下的思源黑体/思源宋体/Noto CJK；</li>
 *   <li>系统字体：宋体（simsun.ttc）→ 黑体（simhei.ttf）→ 微软雅黑 → Noto CJK → 苹方；</li>
 *   <li>兜底：iText 内置 itext-asian 的 STSong-Light，保证任何环境都不会渲染出方框。</li>
 * </ol>
 *
 * <p>前三级一律以 {@code IDENTITY_H + EMBEDDED} 嵌入子集化字体，PDF 自带字形与 ToUnicode 映射，
 * 既可离线查看也可被 {@code PdfTextExtractor} 正确提取中文。
 */
public final class PdfUtil {

    private static final Logger log = LoggerFactory.getLogger(PdfUtil.class);

    /** 指定中文字体文件的系统属性名。 */
    public static final String FONT_PROPERTY = "campusloop.pdf.font";
    /** 指定中文字体文件的环境变量名。 */
    public static final String FONT_ENV = "CAMPUSLOOP_PDF_FONT";
    /** classpath 字体前缀。 */
    public static final String CLASSPATH_PREFIX = "classpath:";
    /** 兜底 CJK 字体（itext-asian 内置，无需字体文件）。 */
    private static final String FALLBACK_FONT = "STSong-Light";
    private static final String FALLBACK_ENCODING = "UniGB-UCS2-H";

    /** 随包字体候选：思源黑体 → 思源宋体 → Noto CJK。 */
    private static final List<String> BUNDLED_FONT_CANDIDATES = List.of(
            "fonts/SourceHanSansSC-Regular.otf",
            "fonts/SourceHanSansSC-Regular.ttf",
            "fonts/SourceHanSerifSC-Regular.otf",
            "fonts/SourceHanSerifSC-Regular.ttf",
            "fonts/NotoSansCJKsc-Regular.otf",
            "fonts/simsun.ttc",
            "fonts/simhei.ttf"
    );

    /** 系统字体候选：宋体 → 黑体 → 微软雅黑 → Noto CJK → 苹方（Linux/macOS 亦有覆盖）。 */
    private static final List<String> SYSTEM_FONT_CANDIDATES = List.of(
            "C:/Windows/Fonts/simsun.ttc,0",
            "C:/Windows/Fonts/simhei.ttf",
            "C:/Windows/Fonts/msyh.ttc,0",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc,0",
            "/usr/share/fonts/truetype/arphic/uming.ttc,0",
            "/System/Library/Fonts/PingFang.ttc,0"
    );

    private static volatile BaseFont baseFont;
    private static volatile String activeFontName = "未解析";

    private PdfUtil() {
    }

    /** 解析并缓存中文字体（线程安全，双检锁）。 */
    public static BaseFont baseFont() {
        BaseFont bf = baseFont;
        if (bf == null) {
            synchronized (PdfUtil.class) {
                bf = baseFont;
                if (bf == null) {
                    bf = loadBaseFont();
                    baseFont = bf;
                }
            }
        }
        return bf;
    }

    /** 当前实际生效的字体标识，便于部署自检与单元测试断言。 */
    public static String activeFontName() {
        baseFont();
        return activeFontName;
    }

    /**
     * 校验当前字体是否覆盖给定文本的全部非空白字符。
     * 返回 {@code false} 即意味着导出会出现方框，用于测试与启动自检。
     */
    public static boolean supportsAllGlyphs(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        BaseFont bf = baseFont();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                continue;
            }
            if (!bf.charExists(cp)) {
                return false;
            }
        }
        return true;
    }

    private static BaseFont loadBaseFont() {
        String configured = configuredFontPath();
        if (configured != null && !configured.isBlank()) {
            BaseFont bf = tryLoad(configured.trim());
            if (bf != null) {
                activeFontName = configured.trim() + "（显式配置）";
                log.info("PdfUtil 中文字体已启用：{}", activeFontName);
                return bf;
            }
            log.warn("PdfUtil 配置的字体不可用，回退候选列表：{}", configured);
        }
        for (String candidate : BUNDLED_FONT_CANDIDATES) {
            BaseFont bf = tryLoadClasspath(candidate);
            if (bf != null) {
                activeFontName = candidate + "（随包字体）";
                log.info("PdfUtil 中文字体已启用：{}", activeFontName);
                return bf;
            }
        }
        for (String candidate : SYSTEM_FONT_CANDIDATES) {
            BaseFont bf = tryLoadFile(candidate);
            if (bf != null) {
                activeFontName = candidate + "（系统字体）";
                log.info("PdfUtil 中文字体已启用：{}", activeFontName);
                return bf;
            }
        }
        try {
            BaseFont bf = BaseFont.createFont(FALLBACK_FONT, FALLBACK_ENCODING, BaseFont.NOT_EMBEDDED);
            activeFontName = FALLBACK_FONT + "（itext-asian 内置兜底）";
            log.warn("PdfUtil 未找到思源黑体/宋体字体文件，已回退 itext-asian 内置 {}", FALLBACK_FONT);
            return bf;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE,
                    "中文字体不可用，无法生成捐赠凭证 PDF: " + ex.getMessage());
        }
    }

    private static String configuredFontPath() {
        String fromProperty = System.getProperty(FONT_PROPERTY);
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty;
        }
        return System.getenv(FONT_ENV);
    }

    /** 按显式配置加载：支持 classpath: 前缀与文件系统路径。 */
    private static BaseFont tryLoad(String location) {
        if (location.startsWith(CLASSPATH_PREFIX)) {
            return tryLoadClasspath(location.substring(CLASSPATH_PREFIX.length()));
        }
        return tryLoadFile(location);
    }

    private static BaseFont tryLoadFile(String path) {
        try {
            return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        } catch (Exception ex) {
            log.debug("PdfUtil 字体候选不可用 {}: {}", path, ex.getMessage());
            return null;
        }
    }

    /**
     * 从 classpath 读取字体字节后嵌入。
     * 先按原名字面尝试，TTC 再补一次 {@code ,0} 字面索引。
     */
    private static BaseFont tryLoadClasspath(String resource) {
        byte[] bytes = readClasspath(resource);
        if (bytes == null) {
            return null;
        }
        for (String fontName : ttcNameVariants(resource)) {
            try {
                return BaseFont.createFont(fontName, BaseFont.IDENTITY_H, BaseFont.EMBEDDED,
                        true, bytes, null);
            } catch (Exception ex) {
                log.debug("PdfUtil classpath 字体不可用 {}: {}", fontName, ex.getMessage());
            }
        }
        return null;
    }

    private static List<String> ttcNameVariants(String resource) {
        if (resource.toLowerCase().endsWith(".ttc")) {
            return List.of(resource, resource + ",0");
        }
        return List.of(resource);
    }

    private static byte[] readClasspath(String resource) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = PdfUtil.class.getClassLoader();
        }
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        } catch (Exception ex) {
            log.debug("PdfUtil 读取 classpath 字体失败 {}: {}", resource, ex.getMessage());
            return null;
        }
    }

    /** 捐赠电子凭证渲染所需的脱敏数据（不含学号、手机号、真实邮箱）。 */
    public static class CertData {
        private final String certificateNo;
        private final String donorAlias;
        private final String clubName;
        private final String itemTitle;
        private final int receivedQty;
        private final String auditTime;
        private final String verifyUrl;

        public CertData(String certificateNo, String donorAlias, String clubName,
                        String itemTitle, int receivedQty, String auditTime, String verifyUrl) {
            this.certificateNo = certificateNo;
            this.donorAlias = donorAlias;
            this.clubName = clubName;
            this.itemTitle = itemTitle;
            this.receivedQty = receivedQty;
            this.auditTime = auditTime;
            this.verifyUrl = verifyUrl;
        }

        public String getCertificateNo() {
            return certificateNo;
        }

        public String getDonorAlias() {
            return donorAlias;
        }

        public String getClubName() {
            return clubName;
        }

        public String getItemTitle() {
            return itemTitle;
        }

        public int getReceivedQty() {
            return receivedQty;
        }

        public String getAuditTime() {
            return auditTime;
        }

        public String getVerifyUrl() {
            return verifyUrl;
        }
    }

    /** 凭证标题，测试用于断言中文可提取且无方框。 */
    public static final String CERT_TITLE = "校园闲置互助流转平台 · 公益捐赠电子凭证";

    public static void renderDonationPdf(CertData data, OutputStream out) {
        BaseFont bf = baseFont();
        Document document = new Document(PageSize.A4, 54, 54, 54, 54);
        try {
            PdfWriter.getInstance(document, out);
            document.addTitle(CERT_TITLE);
            document.addAuthor("Campus Loop 中南蓝集");
            document.addSubject("公益捐赠实收核验凭证");
            document.open();

            Font titleFont = new Font(bf, 20, Font.BOLD);
            Font subFont = new Font(bf, 11, Font.NORMAL);
            Font labelFont = new Font(bf, 12, Font.BOLD);
            Font valFont = new Font(bf, 12, Font.NORMAL);

            Paragraph title = new Paragraph(CERT_TITLE, titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(8f);
            document.add(title);

            Paragraph sub = new Paragraph("Campus Loop 中南蓝集 · 实收核验凭证", subFont);
            sub.setAlignment(Element.ALIGN_CENTER);
            sub.setSpacingAfter(20f);
            document.add(sub);

            PdfPTable table = new PdfPTable(new float[]{1.4f, 3.2f});
            table.setWidthPercentage(100);
            addRow(table, "凭证编号", data.getCertificateNo(), labelFont, valFont);
            addRow(table, "捐赠人", data.getDonorAlias(), labelFont, valFont);
            addRow(table, "接收社团", data.getClubName(), labelFont, valFont);
            addRow(table, "捐赠物品", data.getItemTitle(), labelFont, valFont);
            addRow(table, "核验实收数量", data.getReceivedQty() + " 件/册", labelFont, valFont);
            addRow(table, "核验时间", data.getAuditTime(), labelFont, valFont);
            document.add(table);

            String qrContent = (data.getVerifyUrl() == null || data.getVerifyUrl().isBlank())
                    ? data.getCertificateNo()
                    : data.getVerifyUrl();
            byte[] qrBytes = QrCodeUtil.toPngBytes(qrContent, 160);
            Image qrImage = Image.getInstance(qrBytes);
            qrImage.setAlignment(Element.ALIGN_CENTER);
            qrImage.setSpacingBefore(22f);
            document.add(qrImage);

            Paragraph tip = new Paragraph("扫码核验公开公益实收记录（已自动脱敏个人隐私字段）", subFont);
            tip.setAlignment(Element.ALIGN_CENTER);
            tip.setSpacingBefore(6f);
            document.add(tip);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "生成捐赠凭证 PDF 失败: " + ex.getMessage());
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }
    }

    private static void addRow(PdfPTable table, String label, String val, Font labelFont, Font valFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, labelFont));
        c1.setPadding(8f);
        PdfPCell c2 = new PdfPCell(new Phrase(val == null ? "-" : val, valFont));
        c2.setPadding(8f);
        table.addCell(c1);
        table.addCell(c2);
    }
}
