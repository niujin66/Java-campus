package com.csu.loop.dto.skill;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * X16 答复技能邀约请求参数
 */
public class SkillInviteRespondDTO {

    @NotNull(message = "通知编号不能为空")
    private Long notifyId;

    @NotBlank(message = "答复决定不能为空")
    @Pattern(regexp = "^(accept|decline)$", message = "decision 仅支持 accept 或 decline")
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
