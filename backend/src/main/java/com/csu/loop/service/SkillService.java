package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.skill.SkillInviteDTO;
import com.csu.loop.dto.skill.SkillInviteRespondDTO;
import com.csu.loop.dto.skill.SkillPublishDTO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillInviteResultVO;
import com.csu.loop.vo.SkillPublishResultVO;
import com.csu.loop.vo.SkillSummaryVO;

import java.util.List;

/**
 * 技能交换板块服务契约（B14～B17、X16）
 */
public interface SkillService {

    /** B14 发布技能（同方向有效上限 3 条） */
    SkillPublishResultVO publish(SkillPublishDTO dto, SessionUser actor);

    /** B15 技能公开分页列表 */
    PageResult<SkillSummaryVO> list(String keyword, Integer skillType, PageQuery query);

    /** B16 技能详情（含与当前登录用户的供需互补分析） */
    SkillDetailVO detail(Long skillId, SessionUser actor);

    /** B17 发起技能互换邀约（按 senderId + requestKey 幂等） */
    SkillInviteResultVO invite(SkillInviteDTO dto, SessionUser actor);

    /** X16 受邀方答复技能邀约（accept / decline） */
    SkillInviteResultVO respondInvite(SkillInviteRespondDTO dto, SessionUser actor);

    /** 查询当前登录用户的有效技能列表（用于配额与管理展示） */
    List<SkillSummaryVO> mySkills(SessionUser actor);
}
