package com.csu.loop.config;

import java.util.Map;

/**
 * 诚信积分规则与阈值集中配置（对齐 DDD V1.5 第四章（七））
 */
public final class CreditRuleConfig {

    private CreditRuleConfig() {
    }

    public static final int PUBLISH_LIMIT_THRESHOLD = 60;
    public static final int OBSERVE_THRESHOLD = 40;

    private static final Map<String, Integer> RULE_MAP = Map.of(
            "publish", 2,
            "finish", 5,
            "good_review", 3,
            "no_show", -10,
            "report_valid", -15,
            "timeout", -10
    );

    public static int getDelta(String reasonType) {
        Integer delta = RULE_MAP.get(reasonType);
        if (delta == null) {
            throw new IllegalArgumentException("未知积分事件类型: " + reasonType);
        }
        return delta;
    }

    public static boolean isValidReason(String reasonType) {
        return RULE_MAP.containsKey(reasonType);
    }
}
