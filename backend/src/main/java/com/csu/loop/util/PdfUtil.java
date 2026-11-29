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

import java.io.OutputStream;

/**
 * 捐赠电子凭证中文 PDF 渲染工具（基于 iText 5 + itext-asian 中文字体）
 */
public final class PdfUtil {

    private PdfUtil() {
    }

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

    public static void renderDonationPdf(CertData data, OutputStream out) {
        Document document = new Document(PageSize.A4, 54, 54, 54, 54);
        try {
            PdfWriter.getInstance(document, out);
            document.open();

            BaseFont bf = BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
            Font titleFont = new Font(bf, 20, Font.BOLD);
            Font subFont = new Font(bf, 11, Font.NORMAL);
            Font labelFont = new Font(bf, 12, Font.BOLD);
            Font valFont = new Font(bf, 12, Font.NORMAL);

            Paragraph title = new Paragraph("校园闲置互助流转平台 · 公益捐赠电子凭证", titleFont);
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
