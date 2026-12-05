package com.csu.loop.dto.order;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * X10 技能换物单服务交付提交/确认入参 DTO
 */
public class OrderSkillCompleteDTO {

    @NotNull(message = "流转单编号不能为空")
    private Long orderId;

    @NotBlank(message = "操作类型不能为空")
    @Pattern(regexp = "^(submit|confirm)$", message = "action 仅支持 submit 或 confirm")
    private String action;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }
}
