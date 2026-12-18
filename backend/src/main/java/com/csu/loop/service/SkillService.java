package com.csu.loop.service;

import com.csu.loop.dto.SkillDTO;
import com.csu.loop.dto.SkillInviteDTO;
import com.csu.loop.dto.SkillQuery;
import com.csu.loop.util.Result;
import com.csu.loop.vo.InviteVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillQuotaVO;
import com.csu.loop.vo.SkillSummaryVO;
import com.csu.loop.vo.SkillVO;

/**
 * 技能交换模块服务（B14–B17、X16 及模块内关闭/配额查询）。
 */
public interface SkillService {

    /** B14 发布技能 */
    Result<SkillVO> publish(SkillDTO dto, SessionUser user);

    /** B15 技能列表（公开，可按互补过滤） */
    Result<PageResult<SkillSummaryVO>> list(SkillQuery query, SessionUser currentUser);

    /** B16 技能详情（含互补标记与原因） */
    Result<SkillDetailVO> detail(Long skillId, SessionUser user);

    /** B17 技能邀约 */
    Result<InviteVO> invite(SkillInviteDTO dto, SessionUser user);

    /** X16 技能邀约答复 */
    Result<InviteVO> respondInvite(Long notifyId, String decision, SessionUser user);

    /** 关闭本人有效技能，释放同方向配额 */
    Result<SkillVO> close(Long skillId, SessionUser user);

    /** 查询当前用户提供/需要两个方向的配额 */
    Result<SkillQuotaVO> quota(SessionUser user);
}
