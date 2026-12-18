package com.csu.loop.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 技能关闭入参（模块内状态管理，用于释放同方向配额）。
 */
public class SkillCloseDTO {

    @NotNull(message = "技能ID不能为空")
    private Long skillId;

    public Long getSkillId() {
        return skillId;
    }

    public void setSkillId(Long skillId) {
        this.skillId = skillId;
    }
}
