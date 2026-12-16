package com.csu.loop.dto.order;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B10 流转单取消入参 DTO（编号必填，取消原因可选）
 */
public class OrderCancelDTO {

    @NotNull(message = "流转单编号不能为空")
    private Long orderId;

    @Size(max = 255, message = "取消原因不能超过 255 字")
    private String reason;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
