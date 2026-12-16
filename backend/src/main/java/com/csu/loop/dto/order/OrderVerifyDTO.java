package com.csu.loop.dto.order;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * B30 现场扫码核销入参 DTO（契约入参只有 {@code verifyCode} 一项）。
 *
 * <p>核销令牌全局唯一（{@code uk_order_verify}），因此服务端据令牌即可定位流转单，
 * 不需要也不接受前端传入的 orderId，避免越权指定他人订单。</p>
 */
public class OrderVerifyDTO {

    /**
     * 当前版本核销令牌（32 位十六进制）。
     *
     * <p>上限 255 而非库中 {@code verify_code varchar(64)}：现场可能把整段二维码载荷
     * （{@code campus-loop://order/verify?...&code=<token>}）直接粘进来，
     * 由 {@code VerifyCodeUtil.extractCode} 提取后再比对，避免这种操作被 1001 挡在门外。</p>
     */
    @NotBlank(message = "核销码不能为空")
    @Size(max = 255, message = "核销码长度不合法")
    private String verifyCode;

    public String getVerifyCode() {
        return verifyCode;
    }

    public void setVerifyCode(String verifyCode) {
        this.verifyCode = verifyCode;
    }
}
