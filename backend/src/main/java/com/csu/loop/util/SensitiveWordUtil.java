package com.csu.loop.util;

import java.util.List;

/**
 * 基础校园违禁词与违规内容过滤工具
 */
public final class SensitiveWordUtil {

    private static final List<String> DEFAULT_WORDS = List.of(
            "代考", "枪手", "作弊器", "管制刀具", "易燃易爆", "刷单", "假证", "赌博", "高利贷"
    );

    private SensitiveWordUtil() {
    }

    public static boolean contains(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String normalized = text.replaceAll("\\s+", "").toLowerCase();
        for (String w : DEFAULT_WORDS) {
            if (normalized.contains(w.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
