package com.csu.loop.dto.donation;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * B18 提交闲置捐赠申请参数
 */
public class DonationApplyDTO {

    @NotNull(message = "捐赠物品编号不能为空")
    private Long itemId;

    @NotNull(message = "接收社团编号不能为空")
    private Long clubId;

    @NotNull(message = "申报数量不能为空")
    @Min(value = 1, message = "申报数量须为正整数")
    private Integer declaredQty;

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public Integer getDeclaredQty() {
        return declaredQty;
    }

    public void setDeclaredQty(Integer declaredQty) {
        this.declaredQty = declaredQty;
    }
}
