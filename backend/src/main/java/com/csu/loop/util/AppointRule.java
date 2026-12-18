package com.csu.loop.util;

import java.time.LocalDateTime;

/**
 * 预约面交与扫码核销的统一业务规则常量（B29～B31 与超时关单共用，避免口径漂移）。
 *
 * <p>概要设计依据：第三章（五）3 与 UI 09「现场核销」——「超时 24h 返回 2012」；
 * 因此<b>预约令牌有效期</b>与<b>超时关单阈值</b>都锚定同一个 24 小时，二者必须同源。</p>
 */
public final class AppointRule {

    /** 面交预约有效期 / 超时关单阈值（小时）：预约时间 + 24h 未核销即视为超时。 */
    public static final int TIMEOUT_HOURS = 24;

    /** 面交地点上限，对齐 {@code exchange_order.appoint_place varchar(50)}。 */
    public static final int PLACE_MAX_LENGTH = 50;

    /** 初始预约版本（未预约），对齐 {@code exchange_order.appoint_version DEFAULT 0}。 */
    public static final int INITIAL_VERSION = 0;

    /** 超时关单原因，写入 {@code exchange_order.close_reason}（varchar(255)）。 */
    public static final String TIMEOUT_CLOSE_REASON = "超时未面交，系统自动关闭";

    private AppointRule() {
    }

    /** 当前版本核销令牌的有效截止时刻 = 预约面交时间 + 24 小时。 */
    public static LocalDateTime expiresAt(LocalDateTime appointTime) {
        return appointTime == null ? null : appointTime.plusHours(TIMEOUT_HOURS);
    }

    /** 超时判定线：预约时间早于该时刻的待面交单即应被关单。 */
    public static LocalDateTime overdueBefore(LocalDateTime now) {
        return now.minusHours(TIMEOUT_HOURS);
    }
}
