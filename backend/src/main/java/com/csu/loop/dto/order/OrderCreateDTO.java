package com.csu.loop.dto.order;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * B08 直接发起流转单入参 DTO
 */
public class OrderCreateDTO {

    @NotNull(message = "目标物品编号不能为空")
    private Long itemId;

    @NotBlank(message = "流转方式不能为空")
    @Pattern(regexp = "^(exchange|consign)$", message = "流转方式仅支持 exchange 或 consign")
    private String tradeMode;

    private Long offerItemId;

    @Size(max = 200, message = "留言不能超过 200 字")
    private String message;

    @NotBlank(message = "requestKey 不能为空")
    @Size(max = 36, message = "requestKey 长度不能超过 36")
    private String requestKey;

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getTradeMode() {
        return tradeMode;
    }

    public void setTradeMode(String tradeMode) {
        this.tradeMode = tradeMode;
    }

    public Long getOfferItemId() {
        return offerItemId;
    }

    public void setOfferItemId(Long offerItemId) {
        this.offerItemId = offerItemId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }
}
