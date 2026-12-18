package com.csu.loop.dto;

/**
 * B15 技能列表查询参数。
 */
public class SkillQuery extends PageQuery {

    private String keyword;

    /** 1 我能提供 / 2 我需要 */
    private Integer skillType;

    /** 入门 / 熟练 / 精通 */
    private String level;

    /** 仅看与我互补的技能（需已登录） */
    private Boolean onlyComplementary;

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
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

    public Boolean getOnlyComplementary() {
        return onlyComplementary;
    }

    public void setOnlyComplementary(Boolean onlyComplementary) {
        this.onlyComplementary = onlyComplementary;
    }
}
