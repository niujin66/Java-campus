package com.csu.loop;

import com.csu.loop.entity.Notify;
import com.csu.loop.entity.Skill;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.SkillMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 技能交换板块（B14～B17、X16）HTTP 层集成测试
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class SkillApiTest {

    private static final long STUDENT_A = 7L;
    private static final long STUDENT_B = 8L;
    private static final long OUTSIDER = 11L;
    private static final String CSRF = "skill-csrf";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private SkillMapper skills;

    @MockitoBean
    private NotifyMapper notifies;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearPage() {
        PageHelper.clearPage();
    }

    @Test
    void publishSkillSucceedsUnderLimitAndRejectsFourthInSameDirectionWith2006() throws Exception {
        givenStudent(STUDENT_A, "王同学");
        lenient().when(skills.countActiveByUserAndType(STUDENT_A, 1)).thenReturn(2);
        lenient().when(skills.insert(any(Skill.class))).thenAnswer(inv -> {
            Skill record = inv.getArgument(0);
            record.setId(501L);
            return 1;
        });

        mvc.perform(post("/api/skill/publish")
                        .session(session(STUDENT_A))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skillName":"Java后端调试","skillType":1,"level":"熟练","description":"可协助SpringBoot调试","expectSkill":"PPT排版"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.skillId").value(501))
                .andExpect(jsonPath("$.data.status").value(1));

        lenient().when(skills.countActiveByUserAndType(STUDENT_A, 1)).thenReturn(3);
        mvc.perform(post("/api/skill/publish")
                        .session(session(STUDENT_A))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skillName":"高数辅导","skillType":1,"level":"精通","expectSkill":"英语口语"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2006));
    }

    @Test
    void publicListIsAccessibleWithoutLogin() throws Exception {
        givenStudent(STUDENT_B, "李同学");
        Skill offer = skillRow(21L, STUDENT_B, "PPT排版", 1, "熟练", "高数辅导");
        lenient().when(skills.selectActivePage("%PPT%", 1))
                .thenAnswer(inv -> pagedRows(List.of(offer)));

        mvc.perform(get("/api/skill/list").param("keyword", "PPT").param("skillType", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].skillId").value(21))
                .andExpect(jsonPath("$.data.list[0].skillName").value("PPT排版"))
                .andExpect(jsonPath("$.data.list[0].publisherName").value("李同学"));
    }

    @Test
    void detailComputesComplementaryReasonsOnlyOnOppositeSupplyDemand() throws Exception {
        givenStudent(STUDENT_A, "王同学");
        givenStudent(STUDENT_B, "李同学");
        Skill target = skillRow(21L, STUDENT_B, "PPT排版", 1, "熟练", "Java调试");
        target.setDescription("擅长答辩PPT设计");
        lenient().when(skills.selectById(21L)).thenReturn(target);

        Skill myNeed = skillRow(31L, STUDENT_A, "PPT", 2, "需要", "Java");
        Skill myOffer = skillRow(32L, STUDENT_A, "Java调试", 1, "熟练", "PPT排版");
        lenient().when(skills.selectActiveByUser(STUDENT_A)).thenReturn(List.of(myNeed, myOffer));

        mvc.perform(get("/api/skill/detail").session(session(STUDENT_A)).param("skillId", "21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.complementary").value(true))
                .andExpect(jsonPath("$.data.complementaryReasons").isArray())
                .andExpect(jsonPath("$.data.complementaryReasons[0]").exists());
    }

    @Test
    void inviteRejectsSelf2007AndDeduplicatesByRequestKey() throws Exception {
        givenStudent(STUDENT_A, "王同学");
        givenStudent(STUDENT_B, "李同学");
        Skill mySkill = skillRow(10L, STUDENT_A, "Java调试", 1, "熟练", "PPT");
        Skill peerSkill = skillRow(21L, STUDENT_B, "PPT排版", 1, "熟练", "Java调试");
        lenient().when(skills.selectById(10L)).thenReturn(mySkill);
        lenient().when(skills.selectById(21L)).thenReturn(peerSkill);

        mvc.perform(post("/api/skill/invite")
                        .session(session(STUDENT_A))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillId\":10,\"message\":\"试试\",\"requestKey\":\"inv-self-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2007));

        lenient().when(notifies.insert(any(Notify.class))).thenAnswer(inv -> {
            Notify n = inv.getArgument(0);
            n.setId(77L);
            return 1;
        });
        mvc.perform(post("/api/skill/invite")
                        .session(session(STUDENT_A))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillId\":21,\"message\":\"周末图书馆互助\",\"requestKey\":\"inv-key-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.notifyId").value(77))
                .andExpect(jsonPath("$.data.decision").value("pending"));

        Notify saved = new Notify();
        saved.setId(77L);
        saved.setDecision("pending");
        lenient().when(notifies.selectBySenderAndRequestKey(STUDENT_A, "inv-key-1")).thenReturn(saved);

        mvc.perform(post("/api/skill/invite")
                        .session(session(STUDENT_A))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillId\":21,\"message\":\"周末图书馆互助\",\"requestKey\":\"inv-key-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.notifyId").value(77));

        verify(notifies, org.mockito.Mockito.times(1)).insert(any(Notify.class));
    }

    @Test
    void respondInviteEnforcesInviteeOwnership1003AndNotifiesSenderOnAccept() throws Exception {
        givenStudent(STUDENT_B, "李同学");
        givenStudent(OUTSIDER, "路人");
        Skill peerSkill = skillRow(21L, STUDENT_B, "PPT排版", 1, "熟练", "Java调试");
        lenient().when(skills.selectById(21L)).thenReturn(peerSkill);

        Notify invite = new Notify();
        invite.setId(88L);
        invite.setUserId(STUDENT_B);
        invite.setSenderId(STUDENT_A);
        invite.setRefId(21L);
        invite.setDecision("pending");
        lenient().when(notifies.selectById(88L)).thenReturn(invite);
        lenient().when(notifies.updateDecisionConditionally(88L, STUDENT_B, "pending", "accept")).thenReturn(1);

        mvc.perform(post("/api/skill/invite/respond")
                        .session(session(OUTSIDER))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notifyId\":88,\"decision\":\"accept\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        verify(notifies, never()).updateDecisionConditionally(eq(88L), eq(OUTSIDER), any(), any());

        mvc.perform(post("/api/skill/invite/respond")
                        .session(session(STUDENT_B))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notifyId\":88,\"decision\":\"accept\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.notifyId").value(88))
                .andExpect(jsonPath("$.data.decision").value("accept"));

        ArgumentCaptor<Notify> sent = ArgumentCaptor.forClass(Notify.class);
        verify(notifies, timeout(5000)).insert(sent.capture());
        assertThat(sent.getValue().getUserId()).isEqualTo(STUDENT_A);
        assertThat(sent.getValue().getTitle()).contains("接受");
    }

    private void givenStudent(long id, String name) {
        User u = new User();
        u.setId(id);
        u.setUsername("stu" + id);
        u.setRealName(name);
        u.setRole(Const.ROLE_STUDENT);
        u.setCampus("新校区");
        u.setCreditScore(100);
        u.setStatus(1);
        u.setAuthStatus(1);
        u.setAuthPending(0);
        lenient().when(users.selectAuthStateById(id)).thenReturn(u);
        lenient().when(users.selectById(id)).thenReturn(u);
    }

    private static Skill skillRow(long id, long userId, String name, int type, String level, String expectSkill) {
        Skill s = new Skill();
        s.setId(id);
        s.setUserId(userId);
        s.setSkillName(name);
        s.setSkillType(type);
        s.setLevel(level);
        s.setExpectSkill(expectSkill);
        s.setStatus(1);
        s.setCreateTime(LocalDateTime.now());
        return s;
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> pagedRows(List<T> rows) {
        Page<T> page = PageHelper.getLocalPage();
        if (page == null) {
            return rows;
        }
        page.addAll(rows);
        page.setTotal(rows.size());
        return page;
    }

    private static MockHttpSession session(long userId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "stu" + userId, "学生" + userId,
                Const.ROLE_STUDENT, "新校区", 1, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }
}
