package com.csu.loop.util;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 时区格式化与面交半小时时段合法性校验工具
 */
public final class DateUtil {

    public static final ZoneId ZONE_SHANGHAI = ZoneId.of("Asia/Shanghai");
    public static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DateUtil() {
    }

    public static String format(LocalDateTime dt) {
        return dt == null ? null : dt.format(DATETIME_FMT);
    }

    /**
     * 校验预约面交时间：09:00 ~ 21:00 之间的半小时整点且晚于当前时间
     */
    public static boolean isHalfHourBetween9And21(LocalDateTime dt) {
        if (dt == null || !dt.isAfter(LocalDateTime.now(ZONE_SHANGHAI))) {
            return false;
        }
        int hour = dt.getHour();
        int minute = dt.getMinute();
        int second = dt.getSecond();
        if (second != 0 || (minute != 0 && minute != 30)) {
            return false;
        }
        if (hour < 9 || hour > 21) {
            return false;
        }
        return !(hour == 21 && minute > 0);
    }

    public static long daysBetween(LocalDateTime start, LocalDateTime end) {
        return ChronoUnit.DAYS.between(start, end);
    }
}
