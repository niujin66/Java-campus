package com.csu.loop.util;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 流转单号、捐赠凭证编号、验真令牌与请求去重键生成器
 */
public final class IdUtil {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private IdUtil() {
    }

    /**
     * 流转单号：yyyyMMdd + 6 位数字
     */
    public static String orderNo() {
        int num = RANDOM.nextInt(1_000_000);
        return LocalDateTime.now(DateUtil.ZONE_SHANGHAI).format(DAY_FMT) + String.format("%06d", num);
    }

    /**
     * 捐赠凭证号：CSU + yyyyMM + 6 位数字
     */
    public static String certNo(String prefix) {
        int num = RANDOM.nextInt(1_000_000);
        String p = (prefix == null || prefix.isBlank()) ? "CSU" : prefix.trim();
        return p + LocalDateTime.now(DateUtil.ZONE_SHANGHAI).format(MONTH_FMT) + String.format("%06d", num);
    }

    public static String uuid36() {
        return UUID.randomUUID().toString();
    }

    public static String verifyToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
