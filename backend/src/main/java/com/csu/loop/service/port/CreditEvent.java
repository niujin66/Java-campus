package com.csu.loop.service.port;

import java.time.LocalDateTime;

/**
 * 信用分联动事件（B22～B25 方向的只读意图，不持有任何信用模块类型）。
 *
 * <p>本记录类型由「预约面交与扫码核销」模块定义，信用模块合并后按 {@link #eventKeyFor(long)} 落
 * {@code credit_log.event_key}（唯一键 {@code uk_credit_event(user_id, event_key)}）即可天然去重：
 * 同一业务事件重复投递不会重复计分。</p>
 *
 * @param orderId       流转单编号
 * @param fromUserId    发起方
 * @param toUserId      物品所有者
 * @param breachingUserId 认定违约方；<b>null 表示本模块没有归属证据</b>，信用模块必须只记录、不得扣分
 * @param reasonType    事件类型，对齐 {@code CreditRuleConfig} 的 reason_type（finish / timeout）
 * @param remark        变动说明（写入 credit_log.remark）
 * @param occurredAt    事件发生时刻（Asia/Shanghai）
 */
public record CreditEvent(Long orderId,
                          Long fromUserId,
                          Long toUserId,
                          Long breachingUserId,
                          String reasonType,
                          String remark,
                          LocalDateTime occurredAt) {

    /** 事件类型：核销完成（对齐 CreditRuleConfig "finish"，+5）。 */
    public static final String REASON_FINISH = "finish";
    /** 事件类型：超时关闭（对齐 CreditRuleConfig "timeout"）。 */
    public static final String REASON_TIMEOUT = "timeout";

    /**
     * 核销完成事件（B30）：对双方各记一次「完成」加分的意图，具体加减由信用模块按规则裁决。
     */
    public static CreditEvent completed(Long orderId, Long fromUserId, Long toUserId, LocalDateTime finishTime) {
        return new CreditEvent(orderId, fromUserId, toUserId, null, REASON_FINISH,
                "流转单核销完成", finishTime);
    }

    /**
     * 超时关单事件（CloseOrderTask）。
     *
     * <p>概要设计第三章（五）3 明确「超时核查须区别未能交接和已认定的爽约责任，避免无证扣双方分」，
     * 而 {@code exchange_order} 没有任何可判定责任方的字段，故本模块<b>恒定不指定</b>
     * {@code breachingUserId}：信用模块收到 null 时必须只落日志、不得扣任何一方分数。</p>
     */
    public static CreditEvent breachedByTimeout(Long orderId, Long fromUserId, Long toUserId,
                                                String remark, LocalDateTime occurredAt) {
        return new CreditEvent(orderId, fromUserId, toUserId, null, REASON_TIMEOUT, remark, occurredAt);
    }

    /**
     * 该事件对指定用户的可重复计算业务键：{@code <reasonType>:order:<orderId>:user:<userId>}。
     *
     * <p>同一订单同一用户同一事件类型永远得到同一个键，信用模块据此实现「重放不重复记分」。</p>
     */
    public String eventKeyFor(Long userId) {
        return reasonType + ":order:" + orderId + ":user:" + userId;
    }
}
