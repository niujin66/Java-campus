package com.csu.loop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B17 技能邀约入参。
 */
public class SkillInviteDTO {

    @NotNull(message = "技能ID不能为空")
    private Long skillId;

    @Size(max = 300, message = "邀约留言长度不能超过300字")
    private String message;

    @NotBlank(message = "请求幂等键不能为空")
    @Size(max = 36, message = "请求幂等键长度不能超过36位")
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
