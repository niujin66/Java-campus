package com.csu.loop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * X16 技能邀约答复入参。
 */
public class SkillInviteRespondDTO {

    @NotNull(message = "通知ID不能为空")
    private Long notifyId;

    /** accept 接受 / decline 婉拒 */
    @NotBlank(message = "答复结果不能为空")
    private String decision;

    public Long getNotifyId() {
        return notifyId;
    }

    public void setNotifyId(Long notifyId) {
        this.notifyId = notifyId;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }
}
