package com.csu.loop.vo;

import java.util.ArrayList;
import java.util.List;

/**
 * B16 技能详情与互补匹配分析视图
 */
public class SkillDetailVO extends SkillSummaryVO {

    private String description;
    private boolean complementary;
    private List<String> complementaryReasons = new ArrayList<>();
    private Integer creditScore;

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isComplementary() {
        return complementary;
    }

    public void setComplementary(boolean complementary) {
        this.complementary = complementary;
    }

    public List<String> getComplementaryReasons() {
        return complementaryReasons;
    }

    public void setComplementaryReasons(List<String> complementaryReasons) {
        this.complementaryReasons = complementaryReasons;
    }

    public Integer getCreditScore() {
        return creditScore;
    }

    public void setCreditScore(Integer creditScore) {
        this.creditScore = creditScore;
    }
}
