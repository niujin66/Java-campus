package com.csu.loop.util;

import com.csu.loop.entity.Skill;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 技能名称归一化与供需互补匹配工具。
 * 归一化规则：全角转半角、英文转小写、去除首尾空白、连续空白折叠为单个空格。
 */
public final class SkillMatcher {

    private SkillMatcher() {
    }

    /**
     * 归一化技能文本。
     */
    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\u3000') {
                c = ' ';
            } else if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            }
            if (Character.isWhitespace(c)) {
                sb.append(' ');
            } else {
                sb.append(Character.toLowerCase(c));
            }
        }
        String trimmed = sb.toString().trim();
        StringBuilder out = new StringBuilder(trimmed.length());
        boolean prevSpace = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == ' ') {
                if (!prevSpace) {
                    out.append(c);
                }
                prevSpace = true;
            } else {
                out.append(c);
                prevSpace = false;
            }
        }
        return out.toString();
    }

    /**
     * 用于包含匹配的紧凑形式：在归一化基础上去掉全部空白。
     */
    public static String compact(String input) {
        String normalized = normalize(input);
        StringBuilder sb = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (!Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 技能文本命中判定：归一化后一方包含另一方即视为命中。
     */
    public static boolean textMatches(String a, String b) {
        String ca = compact(a);
        String cb = compact(b);
        if (ca.isEmpty() || cb.isEmpty()) {
            return false;
        }
        return ca.contains(cb) || cb.contains(ca);
    }

    /**
     * 互补判定：仅当对方提供命中我方需要，或对方需要命中我方提供时成立。
     * 规则：type=1 表示“我能提供”（skillName 为供给、expectSkill 为期望/需求）；
     * type=2 表示“我需要”（skillName 为需求、expectSkill 为可交换的供给）。
     */
    public static boolean isComplementary(Skill target, List<Skill> mySkills) {
        if (target == null || target.getSkillType() == null || mySkills == null || mySkills.isEmpty()) {
            return false;
        }
        List<String> targetSupply = new ArrayList<>();
        List<String> targetDemand = new ArrayList<>();
        splitSupplyDemand(target, targetSupply, targetDemand);
        if (targetSupply.isEmpty() && targetDemand.isEmpty()) {
            return false;
        }
        List<String> mySupply = new ArrayList<>();
        List<String> myDemand = new ArrayList<>();
        for (Skill s : mySkills) {
            if (!isActiveSkill(s)) {
                continue;
            }
            splitSupplyDemand(s, mySupply, myDemand);
        }
        return intersects(targetSupply, myDemand) || intersects(targetDemand, mySupply);
    }

    /**
     * 构建互补匹配原因列表：对方能提供↔我需要、对方需要↔我能提供，并补充同校区依据。
     * 校区相同但供需无交集时不返回任何原因，避免仅凭校区或描述相似误判互补。
     */
    public static List<String> buildMatchReasons(Skill target, List<Skill> mySkills,
                                                 String myCampus, String targetCampus) {
        List<String> reasons = new ArrayList<>();
        if (target == null || target.getSkillType() == null) {
            return reasons;
        }
        List<String> targetSupply = new ArrayList<>();
        List<String> targetDemand = new ArrayList<>();
        splitSupplyDemand(target, targetSupply, targetDemand);
        Set<String> dedup = new LinkedHashSet<>();
        if (mySkills != null) {
            for (Skill s : mySkills) {
                if (!isActiveSkill(s)) {
                    continue;
                }
                List<String> mySupply = new ArrayList<>();
                List<String> myDemand = new ArrayList<>();
                splitSupplyDemand(s, mySupply, myDemand);
                for (String t : targetSupply) {
                    for (String d : myDemand) {
                        if (textMatches(t, d)) {
                            dedup.add("对方能提供「" + t + "」↔我需要「" + d + "」");
                        }
                    }
                }
                for (String t : targetDemand) {
                    for (String supply : mySupply) {
                        if (textMatches(t, supply)) {
                            dedup.add("对方需要「" + t + "」↔我能提供「" + supply + "」");
                        }
                    }
                }
            }
        }
        reasons.addAll(dedup);
        if (!reasons.isEmpty() && myCampus != null && !myCampus.isBlank()
                && targetCampus != null && myCampus.trim().equals(targetCampus.trim())) {
            reasons.add("同校区：" + myCampus.trim());
        }
        return reasons;
    }

    private static boolean isActiveSkill(Skill s) {
        return s != null && s.getStatus() != null && s.getStatus() == 1 && s.getSkillType() != null;
    }

    private static void splitSupplyDemand(Skill skill, List<String> supply, List<String> demand) {
        if (skill == null || skill.getSkillType() == null) {
            return;
        }
        if (skill.getSkillType() == 1) {
            addIfText(supply, skill.getSkillName());
            addIfText(demand, skill.getExpectSkill());
        } else if (skill.getSkillType() == 2) {
            addIfText(demand, skill.getSkillName());
            addIfText(supply, skill.getExpectSkill());
        }
    }

    private static void addIfText(List<String> list, String text) {
        if (text != null && !text.isBlank()) {
            list.add(text.trim());
        }
    }

    private static boolean intersects(List<String> left, List<String> right) {
        for (String l : left) {
            for (String r : right) {
                if (textMatches(l, r)) {
                    return true;
                }
            }
        }
        return false;
    }
}
