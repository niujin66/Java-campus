package com.csu.loop.util;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * 社团捐赠发放台账 XLSX 导出工具（Apache POI）
 */
public final class ExcelUtil {

    private ExcelUtil() {
    }

    public static void writeXlsx(String sheetName, List<String> headers,
                                 List<List<String>> rows, OutputStream out) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(sheetName == null || sheetName.isBlank() ? "台账" : sheetName);
            Row headRow = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                headRow.createCell(i).setCellValue(headers.get(i));
            }
            if (rows != null) {
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r + 1);
                    List<String> cells = rows.get(r);
                    for (int c = 0; c < cells.size(); c++) {
                        row.createCell(c).setCellValue(cells.get(c) == null ? "" : cells.get(c));
                    }
                }
            }
            wb.write(out);
            out.flush();
        }
    }
}
