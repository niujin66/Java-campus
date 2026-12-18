package com.csu.loop.service.impl;

import com.csu.loop.dto.SkillDTO;
import com.csu.loop.dto.SkillInviteDTO;
import com.csu.loop.dto.SkillQuery;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.Skill;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.SkillMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.SkillService;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.util.SensitiveWordUtil;
import com.csu.loop.util.SkillMatcher;
import com.csu.loop.vo.InviteVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillQuotaVO;
import com.csu.loop.vo.SkillSummaryVO;
import com.csu.loop.vo.SkillVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 技能交换模块服务实现。
 */
@Service
public class SkillServiceImpl implements SkillService {

    /** 同一用户同方向有效技能上限 */
    private static final int MAX_ACTIVE_PER_TYPE = 3;

    private static final Set<String> LEVELS = Set.of("入门", "熟练", "精通");

    private static final String DECISION_PENDING = "pending";
    private static final String DECISION_ACCEPT = "accept";
    private static final String DECISION_DECLINE = "decline";

    private final SkillMapper skillMapper;
    private final NotifyMapper notifyMapper;
    private final UserMapper userMapper;

    public SkillServiceImpl(SkillMapper skillMapper, NotifyMapper notifyMapper, UserMapper userMapper) {
        this.skillMapper = skillMapper;
        this.notifyMapper = notifyMapper;
        this.userMapper = userMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<SkillVO> publish(SkillDTO dto, SessionUser user) {
        requireVerifiedStudent(user);
        if (dto == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请求参数不能为空");
        }
        String skillName = trimToNull(dto.getSkillName());
        if (skillName == null || skillName.length() < 2 || skillName.length() > 50) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能名称长度需为2~50字");
        }
        Integer skillType = dto.getSkillType();
        if (skillType == null || (skillType != 1 && skillType != 2)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能方向只能为1（我能提供）或2（我需要）");
        }
        String level = trimToNull(dto.getLevel());
        if (level != null && !LEVELS.contains(level)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "熟练程度只能为入门、熟练或精通");
        }
        String description = trimToNull(dto.getDescription());
        if (description != null && description.length() > 500) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能说明长度不能超过500字");
        }
        String expectSkill = trimToNull(dto.getExpectSkill());
        if (expectSkill != null && expectSkill.length() > 100) {
            throw new BizException(ErrorCode.PARAM_ERROR, "期望交换技能长度不能超过100字");
        }
        if (SensitiveWordUtil.contains(skillName)
                || SensitiveWordUtil.contains(description)
                || SensitiveWordUtil.contains(expectSkill)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能内容包含违规词，请修改后重试");
        }
        long activeCount = skillMapper.countActiveByUserAndType(user.getUserId(), skillType);
        if (activeCount >= MAX_ACTIVE_PER_TYPE) {
            throw new BizException(ErrorCode.SKILL_LIMIT, "同一方向有效技能最多 3 条，请先关闭已有技能后再发布");
        }
        Skill skill = new Skill();
        skill.setUserId(user.getUserId());
        skill.setSkillName(skillName);
        skill.setSkillType(skillType);
        skill.setLevel(level);
        skill.setDescription(description);
        skill.setExpectSkill(expectSkill);
        skill.setStatus(1);
        skillMapper.insert(skill);
        return Result.ok(new SkillVO(skill.getId(), skill.getStatus()));
    }

    @Override
    public Result<PageResult<SkillSummaryVO>> list(SkillQuery query, SessionUser currentUser) {
        SkillQuery q = query == null ? new SkillQuery() : query;
        Integer skillType = q.getSkillType();
        if (skillType != null && skillType != 1 && skillType != 2) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能方向只能为1（我能提供）或2（我需要）");
        }
        String level = trimToNull(q.getLevel());
        if (level != null && !LEVELS.contains(level)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "熟练程度只能为入门、熟练或精通");
        }
        String keyword = trimToNull(q.getKeyword());
        int page = q.getNormalizedPage();
        int pageSize = q.getNormalizedPageSize();
        boolean onlyComplementary = Boolean.TRUE.equals(q.getOnlyComplementary()) && currentUser != null;
        if (onlyComplementary) {
            List<Skill> mySkills = skillMapper.selectByUserIdAndStatus(currentUser.getUserId(), 1);
            List<Skill> candidates = skillMapper.selectActiveList(keyword, skillType, level);
            List<Skill> matched = new ArrayList<>();
            if (candidates != null) {
                for (Skill s : candidates) {
                    if (s.getUserId() != null && s.getUserId().equals(currentUser.getUserId())) {
                        continue;
                    }
                    if (SkillMatcher.isComplementary(s, mySkills)) {
                        matched.add(s);
                    }
                }
            }
            long total = matched.size();
            int pages = total == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
            int from = (page - 1) * pageSize;
            List<SkillSummaryVO> list = new ArrayList<>();
            if (from < matched.size()) {
                int to = Math.min(from + pageSize, matched.size());
                for (Skill s : matched.subList(from, to)) {
                    list.add(toSummaryVO(s));
                }
            }
            return Result.ok(new PageResult<>(list, total, pages, page, pageSize));
        }
        long total = skillMapper.countActive(keyword, skillType, level);
        int pages = total == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        List<SkillSummaryVO> list = new ArrayList<>();
        if (total > 0) {
            int offset = (page - 1) * pageSize;
            List<Skill> rows = skillMapper.selectActivePage(keyword, skillType, level, offset, pageSize);
            if (rows != null) {
                for (Skill s : rows) {
                    list.add(toSummaryVO(s));
                }
            }
        }
        return Result.ok(new PageResult<>(list, total, pages, page, pageSize));
    }

    @Override
    public Result<SkillDetailVO> detail(Long skillId, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (skillId == null || skillId <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "skillId 不能为空");
        }
        Skill target = skillMapper.selectById(skillId);
        if (target == null || target.getStatus() == null || target.getStatus() != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能不存在或已关闭");
        }
        SkillDetailVO vo = new SkillDetailVO();
        vo.setSkillId(target.getId());
        vo.setUserId(target.getUserId());
        vo.setSkillName(target.getSkillName());
        vo.setSkillType(target.getSkillType());
        vo.setLevel(target.getLevel());
        vo.setStatus(target.getStatus());
        vo.setDescription(target.getDescription());
        vo.setExpectSkill(target.getExpectSkill());
        List<String> reasons = new ArrayList<>();
        if (!user.getUserId().equals(target.getUserId())) {
            List<Skill> mySkills = skillMapper.selectByUserIdAndStatus(user.getUserId(), 1);
            User owner = userMapper.selectById(target.getUserId());
            String targetCampus = owner == null ? null : owner.getCampus();
            reasons = SkillMatcher.buildMatchReasons(target, mySkills, user.getCampus(), targetCampus);
        }
        vo.setComplementary(!reasons.isEmpty());
        vo.setMatchReasons(reasons);
        return Result.ok(vo);
    }

    @Override
    public Result<InviteVO> invite(SkillInviteDTO dto, SessionUser user) {
        requireVerifiedStudent(user);
        if (dto == null || dto.getSkillId() == null || dto.getSkillId() <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能ID不能为空");
        }
        Skill target = skillMapper.selectById(dto.getSkillId());
        if (target == null || target.getStatus() == null || target.getStatus() != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "目标技能不存在或已关闭");
        }
        if (user.getUserId().equals(target.getUserId())) {
            throw new BizException(ErrorCode.SELF_INVITE, "不能向自己发起技能邀约");
        }
        String requestKey = trimToNull(dto.getRequestKey());
        if (requestKey == null || requestKey.length() > 36) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 不能为空且长度不能超过36位");
        }
        String message = trimToNull(dto.getMessage());
        if (message != null && (message.length() > 300 || SensitiveWordUtil.contains(message))) {
            throw new BizException(ErrorCode.PARAM_ERROR, "邀约留言长度不能超过300字或包含违规词");
        }
        Notify existing = notifyMapper.selectBySenderAndRequestKey(user.getUserId(), requestKey);
        if (existing != null) {
            return Result.ok(new InviteVO(existing.getId(), existing.getDecision()));
        }
        String inviterName = displayName(user.getRealName(), user.getUsername());
        String targetName = target.getSkillName() == null ? "技能" : target.getSkillName();
        String content = inviterName + " 想与你交换技能「" + targetName + "」"
                + (message != null ? "：" + message : "，期待与你交流");
        if (content.length() > 500) {
            content = content.substring(0, 500);
        }
        Notify notify = new Notify();
        notify.setUserId(target.getUserId());
        notify.setTitle("技能互换邀约");
        notify.setContent(content);
        notify.setNotifyType("system");
        notify.setIsRead(0);
        notify.setRefId(target.getId());
        notify.setSenderId(user.getUserId());
        notify.setDecision(DECISION_PENDING);
        notify.setRequestKey(requestKey);
        try {
            notifyMapper.insert(notify);
        } catch (DuplicateKeyException ex) {
            Notify dup = notifyMapper.selectBySenderAndRequestKey(user.getUserId(), requestKey);
            if (dup != null) {
                return Result.ok(new InviteVO(dup.getId(), dup.getDecision()));
            }
            throw new BizException(ErrorCode.SYSTEM_ERROR, "邀约提交失败，请重试");
        }
        return Result.ok(new InviteVO(notify.getId(), DECISION_PENDING));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<InviteVO> respondInvite(Long notifyId, String decision, SessionUser user) {
        requireVerifiedStudent(user);
        if (notifyId == null || notifyId <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "通知ID不能为空");
        }
        String normalizedDecision = trimToNull(decision);
        if (!DECISION_ACCEPT.equals(normalizedDecision) && !DECISION_DECLINE.equals(normalizedDecision)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "decision 只能为 accept 或 decline");
        }
        Notify notify = notifyMapper.selectById(notifyId);
        if (notify == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "邀约不存在或已处理");
        }
        if (!user.getUserId().equals(notify.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权答复该邀约");
        }
        if (!DECISION_PENDING.equals(notify.getDecision())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该邀约已处理");
        }
        int rows = notifyMapper.updateDecisionIfPending(notifyId, user.getUserId(), normalizedDecision);
        if (rows != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该邀约已处理");
        }
        if (notify.getSenderId() != null) {
            Skill skill = notify.getRefId() == null ? null : skillMapper.selectById(notify.getRefId());
            String skillPart = (skill != null && skill.getSkillName() != null)
                    ? "「" + skill.getSkillName() + "」" : "";
            String responderName = displayName(user.getRealName(), user.getUsername());
            String replyContent = responderName + " 已"
                    + (DECISION_ACCEPT.equals(normalizedDecision) ? "接受" : "婉拒")
                    + "你发起的技能互换邀约" + skillPart;
            if (replyContent.length() > 500) {
                replyContent = replyContent.substring(0, 500);
            }
            Notify reply = new Notify();
            reply.setUserId(notify.getSenderId());
            reply.setTitle("技能邀约已答复");
            reply.setContent(replyContent);
            reply.setNotifyType("system");
            reply.setIsRead(0);
            reply.setRefId(notify.getRefId());
            reply.setSenderId(user.getUserId());
            notifyMapper.insert(reply);
        }
        return Result.ok(new InviteVO(notifyId, normalizedDecision));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<SkillVO> close(Long skillId, SessionUser user) {
        requireVerifiedStudent(user);
        if (skillId == null || skillId <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能ID不能为空");
        }
        Skill skill = skillMapper.selectById(skillId);
        if (skill == null || skill.getStatus() == null || skill.getStatus() != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能不存在或已关闭");
        }
        if (!user.getUserId().equals(skill.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权关闭他人发布的技能");
        }
        int rows = skillMapper.closeByIdAndUser(skillId, user.getUserId());
        if (rows != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能已关闭");
        }
        return Result.ok(new SkillVO(skillId, 0));
    }

    @Override
    public Result<SkillQuotaVO> quota(SessionUser user) {
        requireVerifiedStudent(user);
        int offerUsed = (int) skillMapper.countActiveByUserAndType(user.getUserId(), 1);
        int wantedUsed = (int) skillMapper.countActiveByUserAndType(user.getUserId(), 2);
        return Result.ok(new SkillQuotaVO(offerUsed, MAX_ACTIVE_PER_TYPE, wantedUsed, MAX_ACTIVE_PER_TYPE));
    }

    private SkillSummaryVO toSummaryVO(Skill s) {
        SkillSummaryVO vo = new SkillSummaryVO();
        vo.setSkillId(s.getId());
        vo.setUserId(s.getUserId());
        vo.setSkillName(s.getSkillName());
        vo.setSkillType(s.getSkillType());
        vo.setLevel(s.getLevel());
        vo.setStatus(s.getStatus());
        return vo;
    }

    private void requireVerifiedStudent(SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (!Const.ROLE_STUDENT.equals(user.getRole())
                || user.getAuthStatus() == null || user.getAuthStatus() != 1) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先完成校园身份核对通过后再操作");
        }
    }

    private String displayName(String realName, String username) {
        if (realName != null && !realName.isBlank()) {
            return realName;
        }
        return username == null ? "" : username;
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
