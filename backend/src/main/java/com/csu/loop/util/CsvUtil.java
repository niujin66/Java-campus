package com.csu.loop.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 统计报表与操作日志 CSV 导出工具（含 UTF-8 BOM 头防止 Excel 打开乱码）
 */
public final class CsvUtil {

    private static final byte[] UTF8_BOM = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private CsvUtil() {
    }

    public static void writeCsv(List<String> headers, List<List<String>> rows, OutputStream out) throws IOException {
        out.write(UTF8_BOM);
        StringBuilder sb = new StringBuilder();
        appendRow(sb, headers);
        if (rows != null) {
            for (List<String> row : rows) {
                appendRow(sb, row);
            }
        }
        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void appendRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            String v = cells.get(i) == null ? "" : cells.get(i);
            String escaped = v.replace("\"", "\"\"");
            sb.append('"').append(escaped).append('"');
        }
        sb.append("\r\n");
    }
}
