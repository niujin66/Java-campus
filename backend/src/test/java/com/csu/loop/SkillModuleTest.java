package com.csu.loop;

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
import com.csu.loop.service.impl.SkillServiceImpl;
import com.csu.loop.util.SkillMatcher;
import com.csu.loop.vo.InviteVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillSummaryVO;
import com.csu.loop.vo.SkillVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 技能交换模块（B14–B17、X16）服务层与匹配工具单元测试。
 */
class SkillModuleTest {

    private SkillMapper skillMapper;
    private NotifyMapper notifyMapper;
    private UserMapper userMapper;
    private SkillServiceImpl service;

    @BeforeEach
    void setUp() {
        skillMapper = mock(SkillMapper.class);
        notifyMapper = mock(NotifyMapper.class);
        userMapper = mock(UserMapper.class);
        service = new SkillServiceImpl(skillMapper, notifyMapper, userMapper);
    }

    private SessionUser student(long id) {
        return new SessionUser(id, "student0" + id, "瑞同学", "student", "新校区", 1, 1);
    }

    private Skill skill(long id, long userId, String name, int type, String expect, int status) {
        Skill s = new Skill();
        s.setId(id);
        s.setUserId(userId);
        s.setSkillName(name);
        s.setSkillType(type);
        s.setLevel("熟练");
        s.setExpectSkill(expect);
        s.setStatus(status);
        return s;
    }

    @Test
    void normalizeHandlesFullWidthCaseAndSpaces() {
        assertEquals("java 辅导", SkillMatcher.normalize("  ＪＡＶＡ　 辅导 "));
        assertTrue(SkillMatcher.textMatches("Java 辅导", "ｊａｖａ 辅导"));
    }

    @Test
    void detectsComplementaryInBothSupplyDemandDirections() {
        Skill target = skill(1L, 6L, "Java 辅导", 1, "吉他", 1);
        Skill mine = skill(2L, 5L, "ｊａｖａ 辅导", 2, "吉他", 1);
        assertTrue(SkillMatcher.isComplementary(target, List.of(mine)));

        Skill target2 = skill(3L, 6L, "吉他", 2, "Java 辅导", 1);
        Skill mine2 = skill(4L, 5L, "吉他", 1, "ｊａｖａ 辅导", 1);
        assertTrue(SkillMatcher.isComplementary(target2, List.of(mine2)));
    }

    @Test
    void sameCampusAloneIsNotComplementary() {
        Skill target = skill(1L, 6L, "Java 辅导", 1, null, 1);
        assertFalse(SkillMatcher.isComplementary(target, List.of()));
        List<String> reasons = SkillMatcher.buildMatchReasons(target, List.of(), "新校区", "新校区");
        assertTrue(reasons.isEmpty());
    }

    @Test
    void detailBuildsComplementaryReasonsAndCampusEvidence() {
        Skill target = skill(10L, 6L, "Java 辅导", 1, "吉他", 1);
        when(skillMapper.selectById(10L)).thenReturn(target);
        when(skillMapper.selectByUserIdAndStatus(5L, 1))
                .thenReturn(List.of(skill(11L, 5L, "ｊａｖａ 辅导", 2, "吉他", 1)));
        User owner = new User();
        owner.setId(6L);
        owner.setCampus("新校区");
        when(userMapper.selectById(6L)).thenReturn(owner);

        SkillDetailVO vo = service.detail(10L, student(5L)).getData();
        assertTrue(vo.getComplementary());
        assertTrue(vo.getMatchReasons().stream().anyMatch(r -> r.contains("对方能提供")));
        assertTrue(vo.getMatchReasons().contains("同校区：新校区"));
        assertEquals("Java 辅导", vo.getSkillName());
    }

    @Test
    void detailOfOwnSkillIsNotComplementary() {
        Skill target = skill(10L, 5L, "Java 辅导", 1, "吉他", 1);
        when(skillMapper.selectById(10L)).thenReturn(target);
        SkillDetailVO vo = service.detail(10L, student(5L)).getData();
        assertFalse(vo.getComplementary());
        assertTrue(vo.getMatchReasons().isEmpty());
    }

    @Test
    void detailRejectsClosedSkill() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "Java 辅导", 1, null, 0));
        BizException ex = assertThrows(BizException.class, () -> service.detail(10L, student(5L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void publishRejectsFourthActiveSkillOfSameType() {
        when(skillMapper.countActiveByUserAndType(5L, 1)).thenReturn(3L);
        SkillDTO dto = new SkillDTO();
        dto.setSkillName("Java 辅导");
        dto.setSkillType(1);
        dto.setLevel("熟练");
        BizException ex = assertThrows(BizException.class, () -> service.publish(dto, student(5L)));
        assertEquals(ErrorCode.SKILL_LIMIT, ex.getErrorCode());
        verify(skillMapper, never()).insert(any(Skill.class));
    }

    @Test
    void publishCreatesActiveSkillWhenQuotaAvailable() {
        when(skillMapper.countActiveByUserAndType(5L, 1)).thenReturn(2L);
        doAnswer(inv -> {
            Skill s = inv.getArgument(0);
            s.setId(99L);
            return 1;
        }).when(skillMapper).insert(any(Skill.class));
        SkillDTO dto = new SkillDTO();
        dto.setSkillName("Java 辅导");
        dto.setSkillType(1);
        dto.setLevel("熟练");
        dto.setDescription("可辅导基础语法");

        SkillVO vo = service.publish(dto, student(5L)).getData();
        assertEquals(99L, vo.getSkillId());
        assertEquals(1, vo.getStatus());
        verify(skillMapper, never()).countActiveByUserAndType(5L, 2);
    }

    @Test
    void publishRejectsSensitiveWords() {
        SkillDTO dto = new SkillDTO();
        dto.setSkillName("代考辅导");
        dto.setSkillType(1);
        BizException ex = assertThrows(BizException.class, () -> service.publish(dto, student(5L)));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        verify(skillMapper, never()).insert(any(Skill.class));
    }

    @Test
    void publishRejectsUnverifiedStudent() {
        SessionUser unverified = new SessionUser(5L, "student01", "瑞同学", "student", "新校区", 0, 1);
        SkillDTO dto = new SkillDTO();
        dto.setSkillName("Java 辅导");
        dto.setSkillType(1);
        BizException ex = assertThrows(BizException.class, () -> service.publish(dto, unverified));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void listOnlyComplementaryFiltersOwnAndUnmatchedCandidates() {
        Skill my = skill(11L, 5L, "ｊａｖａ 辅导", 2, "吉他", 1);
        Skill match = skill(12L, 6L, "Java 辅导", 1, null, 1);
        Skill unmatched = skill(13L, 7L, "摄影", 1, null, 1);
        Skill own = skill(14L, 5L, "Java 辅导", 1, null, 1);
        when(skillMapper.selectByUserIdAndStatus(5L, 1)).thenReturn(List.of(my));
        when(skillMapper.selectActiveList(isNull(), isNull(), isNull()))
                .thenReturn(List.of(match, unmatched, own));

        SkillQuery query = new SkillQuery();
        query.setOnlyComplementary(true);
        PageResult<SkillSummaryVO> page = service.list(query, student(5L)).getData();

        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getPages());
        assertEquals(12L, page.getList().get(0).getSkillId());
    }

    @Test
    void listPaginatesActiveSkills() {
        Skill s = skill(20L, 6L, "Java 辅导", 1, null, 1);
        when(skillMapper.countActive("java", 1, "熟练")).thenReturn(1L);
        when(skillMapper.selectActivePage("java", 1, "熟练", 0, 12)).thenReturn(List.of(s));

        SkillQuery query = new SkillQuery();
        query.setKeyword(" java ");
        query.setSkillType(1);
        query.setLevel("熟练");
        PageResult<SkillSummaryVO> page = service.list(query, null).getData();

        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getPages());
        assertEquals(12, page.getPageSize());
        assertEquals("Java 辅导", page.getList().get(0).getSkillName());
    }

    @Test
    void inviteSelfRejectedWith2007() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 5L, "Java 辅导", 1, null, 1));
        SkillInviteDTO dto = new SkillInviteDTO();
        dto.setSkillId(10L);
        dto.setRequestKey("req-self");
        BizException ex = assertThrows(BizException.class, () -> service.invite(dto, student(5L)));
        assertEquals(ErrorCode.SELF_INVITE, ex.getErrorCode());
        verify(notifyMapper, never()).insert(any(Notify.class));
    }

    @Test
    void inviteIsIdempotentForSameRequestKey() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "吉他教学", 1, null, 1));
        Notify existing = new Notify();
        existing.setId(77L);
        existing.setDecision("pending");
        when(notifyMapper.selectBySenderAndRequestKey(5L, "req-1")).thenReturn(existing);

        SkillInviteDTO dto = new SkillInviteDTO();
        dto.setSkillId(10L);
        dto.setRequestKey("req-1");
        InviteVO vo = service.invite(dto, student(5L)).getData();

        assertEquals(77L, vo.getNotifyId());
        assertEquals("pending", vo.getDecision());
        verify(notifyMapper, never()).insert(any(Notify.class));
    }

    @Test
    void inviteCreatesPendingNotificationForTargetOwner() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "吉他教学", 1, null, 1));
        when(notifyMapper.selectBySenderAndRequestKey(5L, "req-2")).thenReturn(null);
        doAnswer(inv -> {
            Notify n = inv.getArgument(0);
            n.setId(88L);
            return 1;
        }).when(notifyMapper).insert(any(Notify.class));

        SkillInviteDTO dto = new SkillInviteDTO();
        dto.setSkillId(10L);
        dto.setRequestKey("req-2");
        dto.setMessage("想换");
        InviteVO vo = service.invite(dto, student(5L)).getData();

        assertEquals(88L, vo.getNotifyId());
        assertEquals("pending", vo.getDecision());
        ArgumentCaptor<Notify> captor = ArgumentCaptor.forClass(Notify.class);
        verify(notifyMapper).insert(captor.capture());
        Notify saved = captor.getValue();
        assertEquals(6L, saved.getUserId());
        assertEquals(5L, saved.getSenderId());
        assertEquals(10L, saved.getRefId());
        assertEquals("pending", saved.getDecision());
        assertEquals("req-2", saved.getRequestKey());
        assertEquals("system", saved.getNotifyType());
    }

    @Test
    void inviteHandlesConcurrentDuplicateKeyByIdempotentLookup() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "吉他教学", 1, null, 1));
        Notify existing = new Notify();
        existing.setId(77L);
        existing.setDecision("pending");
        when(notifyMapper.selectBySenderAndRequestKey(5L, "req-3")).thenReturn(null, existing);
        when(notifyMapper.insert(any(Notify.class))).thenThrow(new DuplicateKeyException("uk_invite_request"));

        SkillInviteDTO dto = new SkillInviteDTO();
        dto.setSkillId(10L);
        dto.setRequestKey("req-3");
        InviteVO vo = service.invite(dto, student(5L)).getData();

        assertEquals(77L, vo.getNotifyId());
        assertEquals("pending", vo.getDecision());
    }

    @Test
    void inviteRejectsClosedTargetSkill() {
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "吉他教学", 1, null, 0));
        SkillInviteDTO dto = new SkillInviteDTO();
        dto.setSkillId(10L);
        dto.setRequestKey("req-closed");
        BizException ex = assertThrows(BizException.class, () -> service.invite(dto, student(5L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void respondInviteUpdatesDecisionAndNotifiesSender() {
        Notify n = new Notify();
        n.setId(50L);
        n.setUserId(5L);
        n.setSenderId(6L);
        n.setRefId(10L);
        n.setDecision("pending");
        when(notifyMapper.selectById(50L)).thenReturn(n);
        when(notifyMapper.updateDecisionIfPending(50L, 5L, "accept")).thenReturn(1);
        when(skillMapper.selectById(10L)).thenReturn(skill(10L, 6L, "吉他教学", 1, null, 1));

        InviteVO vo = service.respondInvite(50L, "accept", student(5L)).getData();
        assertEquals(50L, vo.getNotifyId());
        assertEquals("accept", vo.getDecision());

        ArgumentCaptor<Notify> captor = ArgumentCaptor.forClass(Notify.class);
        verify(notifyMapper).insert(captor.capture());
        Notify reply = captor.getValue();
        assertEquals(6L, reply.getUserId());
        assertEquals(5L, reply.getSenderId());
        assertEquals(10L, reply.getRefId());
        assertEquals("system", reply.getNotifyType());
        assertEquals(null, reply.getRequestKey());
        assertEquals(null, reply.getDecision());
    }

    @Test
    void respondInviteByNonInviteeForbidden() {
        Notify n = new Notify();
        n.setId(51L);
        n.setUserId(6L);
        n.setSenderId(5L);
        n.setDecision("pending");
        when(notifyMapper.selectById(51L)).thenReturn(n);

        BizException ex = assertThrows(BizException.class, () -> service.respondInvite(51L, "accept", student(5L)));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(notifyMapper, never()).updateDecisionIfPending(anyLong(), anyLong(), anyString());
    }

    @Test
    void respondInviteTwiceReturnsStatusNotAllowed() {
        Notify n = new Notify();
        n.setId(52L);
        n.setUserId(5L);
        n.setSenderId(6L);
        n.setDecision("accept");
        when(notifyMapper.selectById(52L)).thenReturn(n);

        BizException ex = assertThrows(BizException.class, () -> service.respondInvite(52L, "decline", student(5L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
        verify(notifyMapper, never()).updateDecisionIfPending(anyLong(), anyLong(), anyString());
    }

    @Test
    void respondInviteRejectsInvalidDecision() {
        BizException ex = assertThrows(BizException.class,
                () -> service.respondInvite(50L, "maybe", student(5L)));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
    }
}
