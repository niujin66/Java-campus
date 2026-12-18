package com.csu.loop.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * B14 发布技能入参。
 */
public class SkillDTO {

    @NotBlank(message = "技能名称不能为空")
    @Size(min = 2, max = 50, message = "技能名称长度需为2~50字")
    private String skillName;

    /** 1 我能提供 / 2 我需要 */
    @NotNull(message = "技能方向不能为空")
    @Min(value = 1, message = "技能方向只能为1（我能提供）或2（我需要）")
    @Max(value = 2, message = "技能方向只能为1（我能提供）或2（我需要）")
    private Integer skillType;

    /** 入门 / 熟练 / 精通 */
    @Size(max = 20, message = "熟练程度长度不能超过20字")
    private String level;

    @Size(max = 500, message = "技能说明长度不能超过500字")
    private String description;

    @Size(max = 100, message = "期望交换技能长度不能超过100字")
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
