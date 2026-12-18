package com.csu.loop.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * B16 技能详情（含互补标记与匹配依据）。
 */
public class SkillDetailVO extends SkillSummaryVO {

    private String description;

    private String expectSkill;

    private Boolean complementary = Boolean.FALSE;

    private List<String> matchReasons = new ArrayList<>();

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

    public Boolean getComplementary() {
        return complementary;
    }

    public void setComplementary(Boolean complementary) {
        this.complementary = complementary;
    }

    public List<String> getMatchReasons() {
        return matchReasons;
    }

    public void setMatchReasons(List<String> matchReasons) {
        this.matchReasons = matchReasons == null ? new ArrayList<>() : matchReasons;
    }
}
