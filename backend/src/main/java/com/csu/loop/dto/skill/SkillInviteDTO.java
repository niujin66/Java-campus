package com.csu.loop.dto.skill;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B17 发起技能互换邀约请求参数
 */
public class SkillInviteDTO {

    @NotNull(message = "目标技能编号不能为空")
    private Long skillId;

    @Size(max = 300, message = "邀约留言不能超过 300 字")
    private String message;

    @NotBlank(message = "requestKey 不能为空")
    @Size(max = 36, message = "requestKey 长度不能超过 36")
    private String requestKey;

    public Long getSkillId() {
        return skillId;
    }

    public void setSkillId(Long skillId) {
        this.skillId = skillId;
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
