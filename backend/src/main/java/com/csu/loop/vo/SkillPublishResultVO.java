package com.csu.loop.vo;

/**
 * B14 发布技能返回结果
 */
public class SkillPublishResultVO {

    private Long skillId;
    private Integer status;

    public SkillPublishResultVO() {
    }

    public SkillPublishResultVO(Long skillId, Integer status) {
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
