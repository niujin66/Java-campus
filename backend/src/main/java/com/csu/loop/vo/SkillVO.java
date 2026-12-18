package com.csu.loop.vo;

/**
 * 技能发布/关闭结果。
 */
public class SkillVO {

    private Long skillId;

    private Integer status;

    public SkillVO() {
    }

    public SkillVO(Long skillId, Integer status) {
        this.skillId = skillId;
        this.status = status;
    }

    public Long getSkillId() {
        return skillId;
    }

    public void setSkillId(Long skillId) {
        this.skillId = skillId;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
