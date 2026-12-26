package com.csu.loop;

import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.PasswordUtil;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 页面 19 个人中心 / 14 信用档案（B43、B44、B45、X06）接口测试。
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class UserCenterApiTest {

    private static final String DEMO_HASH =
            "$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private SafeRedisHelper safeRedisHelper;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @Test
    void profileReturnsWhitelistMaskedStudentNoAndStats() throws Exception {
        stubAuthenticated();
        stubProfile(account());
        given(users.countOnSaleItems(5L)).willReturn(2L);
        given(users.countOngoingOrders(5L)).willReturn(3L);

        mvc.perform(get("/api/user/profile").session(session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.nickname").value("student01"))
                .andExpect(jsonPath("$.data.studentNo").value("8204****01"))
                .andExpect(jsonPath("$.data.creditLevel").value("优秀"))
                .andExpect(jsonPath("$.data.onSaleCount").value(2))
                .andExpect(jsonPath("$.data.ongoingOrderCount").value(3))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.verifyCode").doesNotExist())
                .andExpect(jsonPath("$.data.userId").doesNotExist());
    }

    @Test
    void profileUpdateIgnoresPrivilegedFieldsAndOnlyWritesWhitelistColumns() throws Exception {
        stubAuthenticated();
        User after = account();
        after.setRealName("新姓名");
        stubProfile(after);
        given(users.updateProfile(5L, "新姓名", "新学院", "本部", "QQ: 12345")).willReturn(1);

        String body = """
                {"realName":"新姓名","college":"新学院","campus":"本部","contact":"QQ: 12345",
                 "creditScore":999,"role":"admin","authStatus":0,"studentNo":"000000","status":0,"userId":6}
                """;
        mvc.perform(post("/api/user/profile/update").session(session())
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.realName").value("新姓名"))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        verify(users).updateProfile(5L, "新姓名", "新学院", "本部", "QQ: 12345");
        verify(users, never()).updateById(any(User.class));
        verify(users, never()).selectProfileById(6L);
    }

    @Test
    void passwordChangeRejectsMismatchedNewPasswords() throws Exception {
        stubAuthenticated();
        mvc.perform(post("/api/user/password").session(session())
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"123456\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass124\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
        verify(users, never()).updatePassword(anyLong(), anyString());
    }

    @Test
    void passwordChangeRejectsWrongOldPasswordWith2013() throws Exception {
        stubAuthenticated();
        given(users.selectPasswordById(5L)).willReturn(DEMO_HASH);
        given(safeRedisHelper.getWithStatus(anyString())).willReturn(SafeRedisHelper.RedisRead.ok(null));
        mvc.perform(post("/api/user/password").session(session())
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrongpass\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2013));
        verify(users, never()).updatePassword(anyLong(), anyString());
    }

    @Test
    void passwordChangeUpdatesBcryptHashAndRotatesSessionId() throws Exception {
        stubAuthenticated();
        given(users.selectPasswordById(5L)).willReturn(DEMO_HASH);
        given(safeRedisHelper.getWithStatus(anyString())).willReturn(SafeRedisHelper.RedisRead.ok(null));
        given(users.updatePassword(eq(5L), anyString())).willReturn(1);
        MockHttpSession session = session();
        String before = session.getId();

        MvcResult result = mvc.perform(post("/api/user/password").session(session)
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"123456\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\",\"userId\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();

        org.mockito.ArgumentCaptor<String> hash = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(users).updatePassword(eq(5L), hash.capture());
        assertThat(PasswordUtil.matches("newpass123", hash.getValue())).isTrue();
        assertThat(hash.getValue()).isNotEqualTo(DEMO_HASH);
        String after = result.getRequest().getSession(false).getId();
        assertThat(after).isNotEqualTo(before);
        assertThat(result.getRequest().getSession(false).getAttribute(Const.SESSION_USER)).isNotNull();
        verify(users, never()).selectPasswordById(6L);
    }

    @Test
    void passwordChangeLocksAfterFiveFailures() throws Exception {
        stubAuthenticated();
        given(safeRedisHelper.getWithStatus(anyString())).willReturn(SafeRedisHelper.RedisRead.ok("5"));
        mvc.perform(post("/api/user/password").session(session())
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"123456\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2013));
        verify(users, never()).selectPasswordById(anyLong());
    }

    @Test
    void passwordChangeProceedsWhenRedisUnavailable() throws Exception {
        stubAuthenticated();
        given(safeRedisHelper.getWithStatus(anyString())).willReturn(SafeRedisHelper.RedisRead.unavailable());
        given(users.selectPasswordById(5L)).willReturn(DEMO_HASH);
        given(users.updatePassword(eq(5L), anyString())).willReturn(1);
        mvc.perform(post("/api/user/password").session(session())
                        .header(Const.CSRF_HEADER, "csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"123456\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void creditSummaryReturnsOwnScoreScaleAndRecentEntries() throws Exception {
        stubAuthenticated();
        stubProfile(account());
        CreditLog first = credit(11L, 5, "finish", "完成流转");
        CreditLog second = credit(12L, -10, "no_show", "爽约");
        given(users.selectRecentCreditLogs(5L, 5)).willReturn(List.of(first, second));

        mvc.perform(get("/api/user/credit").session(session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.creditScore").value(96))
                .andExpect(jsonPath("$.data.creditLevel").value("优秀"))
                .andExpect(jsonPath("$.data.levelScale.length()").value(4))
                .andExpect(jsonPath("$.data.recentEntries.length()").value(2))
                .andExpect(jsonPath("$.data.recentEntries[0].creditLogId").value(11));
        verify(users).selectRecentCreditLogs(5L, 5);
    }

    private static CreditLog credit(Long id, int change, String reason, String remark) {
        CreditLog log = new CreditLog();
        log.setId(id);
        log.setChangeValue(change);
        log.setReasonType(reason);
        log.setRefId(3L);
        log.setRemark(remark);
        log.setCreateTime(LocalDateTime.now());
        return log;
    }

    private void stubAuthenticated() {
        given(users.selectAuthStateById(5L)).willReturn(account());
    }

    private void stubProfile(User user) {
        given(users.selectProfileById(5L)).willReturn(user);
    }

    private static User account() {
        User user = new User();
        user.setId(5L);
        user.setUsername("student01");
        user.setRealName("瑞同学");
        user.setPassword(DEMO_HASH);
        user.setRole("student");
        user.setStudentNo("8204240101");
        user.setCollege("计算机学院");
        user.setCampus("新校区");
        user.setContact("QQ: 10086001");
        user.setCreditScore(96);
        user.setAuthStatus(1);
        user.setStatus(1);
        user.setAuthPending(0);
        return user;
    }

    private static MockHttpSession session() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER,
                new SessionUser(5L, "student01", "瑞同学", "student", "新校区", 1, 1));
        session.setAttribute(Const.SESSION_CSRF, "csrf-token");
        return session;
    }
}
