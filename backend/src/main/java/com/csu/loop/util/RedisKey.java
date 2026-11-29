package com.csu.loop.util;

/**
 * 全站 6 类 Redis 键命名规范（对齐 DDD V1.5 第三章（六））
 */
public final class RedisKey {

    private RedisKey() {
    }

    public static String tagUser(Long uid) {
        return "tag:user:" + uid;
    }

    public static String recUser(Long uid) {
        return "rec:user:" + uid;
    }

    public static String hotItem(String campus) {
        return "hot:item:" + campus;
    }

    public static String hotSearch() {
        return "hot:search";
    }

    public static String verifyCode(String stuNo) {
        return "verify:code:" + stuNo;
    }

    public static String activityQuota(Long id) {
        return "activity:quota:" + id;
    }
}
