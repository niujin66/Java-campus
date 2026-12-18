package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.skill.SkillInviteDTO;
import com.csu.loop.dto.skill.SkillInviteRespondDTO;
import com.csu.loop.dto.skill.SkillPublishDTO;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.Skill;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.SkillMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.SensitiveWordUtil;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillInviteResultVO;
import com.csu.loop.vo.SkillPublishResultVO;
import com.csu.loop.vo.SkillSummaryVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 技能交换板块业务实现（B14～B17、X16）
 */
@Service
public class SkillServiceImpl implements SkillService {

    public static final int TYPE_OFFER = 1;
    public static final int TYPE_NEED = 2;
    public static final int STATUS_ACTIVE = 1;
    public static final int MAX_ACTIVE_PER_DIRECTION = 3;

    private static final String DECISION_PENDING = "pending";
    private static final String DECISION_ACCEPT = "accept";
    private static final String DECISION_DECLINE = "decline";

    private final SkillMapper skills;
    private final NotifyMapper notifies;
    private final UserMapper users;
    private final NotifySender notifySender;

    public SkillServiceImpl(SkillMapper skills, NotifyMapper notifies, UserMapper users, NotifySender notifySender) {
        this.skills = skills;
        this.notifies = notifies;
        this.users = users;
        this.notifySender = notifySender;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillPublishResultVO publish(SkillPublishDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        if (dto == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "发布参数不能为空");
        }
        String skillName = trimToNull(dto.getSkillName());
        if (skillName == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能名称不能为空");
        }
        Integer skillType = dto.getSkillType();
        if (skillType == null || (skillType != TYPE_OFFER && skillType != TYPE_NEED)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "skillType 仅支持 1(我能提供) 或 2(我需要)");
        }
        String level = trimToNull(dto.getLevel());
        String description = trimToNull(dto.getDescription());
        String expectSkill = trimToNull(dto.getExpectSkill());
        assertNoSensitiveWords(skillName, description, expectSkill);

        Long userId = actor.getUserId();
        int activeCount = skills.countActiveByUserAndType(userId, skillType);
        if (activeCount >= MAX_ACTIVE_PER_DIRECTION) {
            throw new BizException(ErrorCode.SKILL_LIMIT);
        }

        Skill skill = new Skill();
        skill.setUserId(userId);
        skill.setSkillName(skillName);
        skill.setSkillType(skillType);
        skill.setLevel(level);
        skill.setDescription(description);
        skill.setExpectSkill(expectSkill);
        skill.setStatus(STATUS_ACTIVE);
        skill.setCreateTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));
        if (skills.insert(skill) != 1) {
            throw new BizException(ErrorCode.SYSTEM_ERROR);
        }
        return new SkillPublishResultVO(skill.getId(), STATUS_ACTIVE);
    }

    @Override
    public PageResult<SkillSummaryVO> list(String keyword, Integer skillType, PageQuery query) {
        if (skillType != null && skillType != TYPE_OFFER && skillType != TYPE_NEED) {
            throw new BizException(ErrorCode.PARAM_ERROR, "skillType 仅支持 1 或 2");
        }
        PageQuery pageQuery = query == null ? new PageQuery() : query;
        String pattern = toLikePattern(keyword);
        Page<Skill> page = PageHelper.startPage(pageQuery.getNormalizedPage(), pageQuery.getNormalizedPageSize())
                .doSelectPage(() -> skills.selectActivePage(pattern, skillType));
        Map<Long, User> publisherCache = new HashMap<>();
        List<SkillSummaryVO> entries = page.stream()
                .map(skill -> toSummary(skill, resolveUser(skill.getUserId(), publisherCache)))
                .toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    @Override
    public SkillDetailVO detail(Long skillId, SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (skillId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能编号不能为空");
        }
        Skill skill = skills.selectById(skillId);
        if (skill == null || !Integer.valueOf(STATUS_ACTIVE).equals(skill.getStatus())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能不存在或已关闭");
        }
        User publisher = skill.getUserId() == null ? null : users.selectById(skill.getUserId());
        SkillDetailVO vo = new SkillDetailVO();
        fillSummary(vo, skill, publisher);
        vo.setDescription(skill.getDescription());
        vo.setCreditScore(publisher == null ? null : publisher.getCreditScore());

        List<Skill> mySkills = skills.selectActiveByUser(actor.getUserId());
        List<String> reasons = computeComplementaryReasons(skill, publisher, mySkills, actor);
        vo.setComplementary(!reasons.isEmpty());
        vo.setComplementaryReasons(reasons);
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public SkillInviteResultVO invite(SkillInviteDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        if (dto == null || dto.getSkillId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能编号不能为空");
        }
        String requestKey = trimToNull(dto.getRequestKey());
        if (requestKey == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 不能为空");
        }
        Long senderId = actor.getUserId();
        Notify existing = notifies.selectBySenderAndRequestKey(senderId, requestKey);
        if (existing != null) {
            return new SkillInviteResultVO(existing.getId(), existing.getDecision());
        }

        Skill skill = skills.selectById(dto.getSkillId());
        if (skill == null || !Integer.valueOf(STATUS_ACTIVE).equals(skill.getStatus())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "目标技能不存在或已关闭");
        }
        if (senderId.equals(skill.getUserId())) {
            throw new BizException(ErrorCode.SELF_INVITE);
        }

        String msg = trimToNull(dto.getMessage());
        if (SensitiveWordUtil.contains(msg)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "邀约留言包含敏感词汇");
        }

        String content = "同学向你的技能「" + skill.getSkillName() + "」发起了互换邀约。"
                + (msg == null ? "" : "留言：" + msg);
        Notify invite = new Notify();
        invite.setUserId(skill.getUserId());
        invite.setSenderId(senderId);
        invite.setTitle("收到技能互换邀约");
        invite.setContent(content);
        invite.setNotifyType(NotifyTemplates.TYPE_SYSTEM);
        invite.setIsRead(NotifyTemplates.UNREAD);
        invite.setRefId(skill.getId());
        invite.setDecision(DECISION_PENDING);
        invite.setRequestKey(requestKey);
        NotifyTemplates.normalize(invite);

        try {
            if (notifies.insert(invite) != 1) {
                throw new BizException(ErrorCode.SYSTEM_ERROR);
            }
        } catch (DuplicateKeyException ex) {
            Notify original = notifies.selectBySenderAndRequestKey(senderId, requestKey);
            if (original != null) {
                return new SkillInviteResultVO(original.getId(), original.getDecision());
            }
            throw ex;
        }
        return new SkillInviteResultVO(invite.getId(), DECISION_PENDING);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillInviteResultVO respondInvite(SkillInviteRespondDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        if (dto == null || dto.getNotifyId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "通知编号不能为空");
        }
        String decision = trimToNull(dto.getDecision());
        if (!DECISION_ACCEPT.equals(decision) && !DECISION_DECLINE.equals(decision)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "decision 仅支持 accept 或 decline");
        }

        Notify invite = notifies.selectById(dto.getNotifyId());
        if (invite == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能邀约不存在");
        }
        Long actorId = actor.getUserId();
        if (!actorId.equals(invite.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅受邀人可答复该技能邀约");
        }
        if (!DECISION_PENDING.equals(invite.getDecision())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该邀约已答复或非待处理邀约");
        }
        if (notifies.updateDecisionConditionally(invite.getId(), actorId, DECISION_PENDING, decision) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "邀约状态已变更，请刷新后重试");
        }

        Skill skill = invite.getRefId() == null ? null : skills.selectById(invite.getRefId());
        if (invite.getSenderId() != null && !invite.getSenderId().equals(actorId)) {
            notifySender.sendAfterCommit(NotifyTemplates.skillInviteResponded(
                    invite.getSenderId(), actorId, invite.getRefId(),
                    skill == null ? null : skill.getSkillName(), decision));
        }
        return new SkillInviteResultVO(invite.getId(), decision);
    }

    @Override
    public List<SkillSummaryVO> mySkills(SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        User me = users.selectById(actor.getUserId());
        List<Skill> list = skills.selectActiveByUser(actor.getUserId());
        if (list == null) {
            return List.of();
        }
        return list.stream().map(skill -> toSummary(skill, me)).toList();
    }

    // ------------------------------------------------------------------ 内部实现

    /**
     * 供需互补匹配：仅当双方供需方向相反且技能关键词匹配时判定为互补（单纯自我描述相似不计入）。
     */
    private List<String> computeComplementaryReasons(Skill target, User publisher,
                                                     List<Skill> mySkills, SessionUser actor) {
        List<String> reasons = new ArrayList<>();
        if (mySkills == null || mySkills.isEmpty() || target.getUserId().equals(actor.getUserId())) {
            return reasons;
        }
        boolean targetOffers = Integer.valueOf(TYPE_OFFER).equals(target.getSkillType());
        for (Skill mine : mySkills) {
            if (mine == null || mine.getSkillType() == null || mine.getSkillType().equals(target.getSkillType())) {
                continue;
            }
            if (targetOffers) {
                if (keywordsMatch(target.getSkillName(), mine.getSkillName())
                        || keywordsMatch(target.getSkillName(), mine.getExpectSkill())) {
                    reasons.add("对方能提供「" + target.getSkillName() + "」↔ 匹配你的需求「" + mine.getSkillName() + "」");
                }
                if (keywordsMatch(target.getExpectSkill(), mine.getExpectSkill())
                        || keywordsMatch(target.getExpectSkill(), mine.getSkillName())) {
                    reasons.add("对方期望「" + target.getExpectSkill() + "」↔ 你发布的相关技能");
                }
            } else {
                if (keywordsMatch(target.getSkillName(), mine.getSkillName())
                        || keywordsMatch(target.getSkillName(), mine.getExpectSkill())) {
                    reasons.add("你发布「" + mine.getSkillName() + "」↔ 正好满足对方所需「" + target.getSkillName() + "」");
                }
                if (keywordsMatch(target.getExpectSkill(), mine.getSkillName())) {
                    reasons.add("你擅长「" + mine.getSkillName() + "」↔ 对方期望获得「" + target.getExpectSkill() + "」");
                }
            }
        }
        if (!reasons.isEmpty() && publisher != null && publisher.getCampus() != null
                && publisher.getCampus().equals(actor.getCampus())) {
            reasons.add("同处于「" + actor.getCampus() + "」，校内线下交接更方便");
        }
        return reasons;
    }

    private static boolean keywordsMatch(String a, String b) {
        String left = normalizeKeyword(a);
        String right = normalizeKeyword(b);
        if (left == null || right == null) {
            return false;
        }
        if (left.contains(right) || right.contains(left)) {
            return true;
        }
        for (String token : left.split("[\\s/、,，;；+]+")) {
            if (token.length() >= 2 && right.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeKeyword(String raw) {
        String s = trimToNull(raw);
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }

    private User resolveUser(Long userId, Map<Long, User> cache) {
        if (userId == null) {
            return null;
        }
        if (cache.containsKey(userId)) {
            return cache.get(userId);
        }
        User user = users.selectById(userId);
        cache.put(userId, user);
        return user;
    }

    private static SkillSummaryVO toSummary(Skill skill, User publisher) {
        SkillSummaryVO vo = new SkillSummaryVO();
        fillSummary(vo, skill, publisher);
        return vo;
    }

    private static void fillSummary(SkillSummaryVO vo, Skill skill, User publisher) {
        vo.setSkillId(skill.getId());
        vo.setUserId(skill.getUserId());
        vo.setSkillName(skill.getSkillName());
        vo.setSkillType(skill.getSkillType());
        vo.setLevel(skill.getLevel());
        vo.setStatus(skill.getStatus());
        vo.setExpectSkill(skill.getExpectSkill());
        vo.setCreateTime(skill.getCreateTime());
        if (publisher != null) {
            vo.setPublisherName(publisher.getRealName() == null || publisher.getRealName().isBlank()
                    ? publisher.getUsername() : publisher.getRealName());
            vo.setCampus(publisher.getCampus());
        }
    }

    private static void assertNoSensitiveWords(String... values) {
        for (String val : values) {
            if (SensitiveWordUtil.contains(val)) {
                throw new BizException(ErrorCode.PARAM_ERROR, "发布内容包含违禁词");
            }
        }
    }

    private static String toLikePattern(String keyword) {
        String trimmed = trimToNull(keyword);
        if (trimmed == null) {
            return null;
        }
        String escaped = trimmed.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
