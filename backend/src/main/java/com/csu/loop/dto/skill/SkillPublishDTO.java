package com.csu.loop.dto.skill;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B14 发布技能请求参数
 */
public class SkillPublishDTO {

    @NotBlank(message = "技能名称不能为空")
    @Size(max = 50, message = "技能名称不能超过 50 字")
    private String skillName;

    /** 1 我能提供 / 2 我需要 */
    @NotNull(message = "技能方向不能为空")
    @Min(value = 1, message = "技能方向仅支持 1(提供) 或 2(需求)")
    @Max(value = 2, message = "技能方向仅支持 1(提供) 或 2(需求)")
    private Integer skillType;

    @Size(max = 20, message = "熟练度不能超过 20 字")
    private String level;

    @Size(max = 500, message = "技能说明不能超过 500 字")
    private String description;

    @Size(max = 100, message = "期望交换的技能不能超过 100 字")
    private String expectSkill;

    public String getSkillName() {
        return skillName;
    }

    public void setSkillName(String skillName) {
        this.skillName = skillName;
    }

    public Integer getSkillType() {
        return skillType;
    }

    public void setSkillType(Integer skillType) {
        this.skillType = skillType;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getExpectSkill() {
        return expectSkill;
    }

    public void setExpectSkill(String expectSkill) {
        this.expectSkill = expectSkill;
    }
}
