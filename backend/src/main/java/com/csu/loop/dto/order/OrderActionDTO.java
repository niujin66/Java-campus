package com.csu.loop.dto.order;

import jakarta.validation.constraints.NotNull;

/**
 * B09/B11 流转单确认、确认完成入参 DTO（仅需流转单编号）
 */
public class OrderActionDTO {

    @NotNull(message = "流转单编号不能为空")
    private Long orderId;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }
}
