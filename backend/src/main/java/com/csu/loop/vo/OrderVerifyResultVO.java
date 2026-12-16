package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * B30 扫码核销出参 VO（契约出参 {@code orderId, orderStatus, finishTime} + 幂等标记）。
 *
 * <p>{@code alreadyVerified=true} 表示「该令牌此前已核销成功，本次为重复扫码」：
 * 订单不会被二次变更、物品不会被二次核销、信用分不会重复计分，页面据此回显**首次完成时间**
 * 并给出幂等提示（契约第三章（五）：重复扫已完成单的当前码显示原 finishTime）。</p>
 */
public class OrderVerifyResultVO {

    private Long orderId;

    /** 核销后订单状态：3 已完成（首次核销与重复扫码都返回 3）。 */
    private Integer orderStatus;

    /** 首次核销完成时间；重复扫码时回显原值。 */
    private LocalDateTime finishTime;

    /** true = 重复扫码的幂等回显，本次未做任何变更。 */
    private boolean alreadyVerified;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Integer getOrderStatus() {
        return orderStatus;
    }

    public void setOrderStatus(Integer orderStatus) {
        this.orderStatus = orderStatus;
    }

    public LocalDateTime getFinishTime() {
        return finishTime;
    }

    public void setFinishTime(LocalDateTime finishTime) {
        this.finishTime = finishTime;
    }

    public boolean isAlreadyVerified() {
        return alreadyVerified;
    }

    public void setAlreadyVerified(boolean alreadyVerified) {
        this.alreadyVerified = alreadyVerified;
    }
}
