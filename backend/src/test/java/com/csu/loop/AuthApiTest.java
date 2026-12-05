package com.csu.loop;

import com.csu.loop.entity.User;
import com.csu.loop.entity.Notify;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.OperLogMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class AuthApiTest {

    private static final String DEMO_HASH =
            "$2a$10$ZjINIzpsjZPDhXLS3HideeBl45D7jDvSqKmC3Vn6oeshYNjdiQSfK";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private NotifyMapper notifications;

    @MockitoBean
    private OperLogMapper operationLogs;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @ParameterizedTest
    @CsvSource({"student,/", "club,/club/donation", "admin,/admin/stats"})
    void loginRotatesSessionAndReturnsOnlyTheRoleProfile(String role, String redirect) throws Exception {
        given(users.selectByUsername("campuser")).willReturn(account(role, 1, 1));
        MockHttpSession previous = session("student", 0);
        String previousId = previous.getId();

        var loggedIn = mvc.perform(post("/api/login").session(previous)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("campuser", "123456", role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userName").value("campuser"))
                .andExpect(jsonPath("$.data.role").value(role))
                .andExpect(jsonPath("$.data.redirect").value(redirect))
                .andExpect(jsonPath("$.data.password").doesNotHaveJsonPath())
                .andExpect(header().exists(Const.CSRF_HEADER))
                .andReturn();
        HttpSession current = loggedIn.getRequest().getSession(false);
        assertThat(previous.isInvalid()).isTrue();
        assertThat(current).isNotNull();
        assertThat(current.getId()).isNotEqualTo(previousId);
        assertThat(loggedIn.getResponse().getHeader(Const.CSRF_HEADER)).isNotEqualTo("old-csrf");
        assertThat(current.getAttribute(Const.SESSION_USER)).isInstanceOf(SessionUser.class);
    }

    @Test
    void invalidCredentialsAndRoleMismatchHaveTheSameResponse() throws Exception {
        given(users.selectByUsername("campuser")).willReturn(account("student", 1, 1));
        for (String request : new String[]{
                loginBody("missing", "123456", "student"),
                loginBody("campuser", "wrongpass", "student"),
                loginBody("campuser", "123456", "admin")
        }) {
            mvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON).content(request))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(1004))
                    .andExpect(jsonPath("$.msg").value("账号或密码错误"));
        }
    }

    @Test
    void disabledAccountCannotLogInOrKeepUsingAnExistingSession() throws Exception {
        User disabled = account("student", 0, 1);
        given(users.selectByUsername("campuser")).willReturn(disabled);
        given(users.selectAuthStateById(7L)).willReturn(disabled);
        mvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("campuser", "123456", "student")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1005));

        MockHttpSession previous = session("student", 1);
        mvc.perform(get("/api/auth/session").session(previous))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1005));
        assertThat(previous.isInvalid()).isTrue();
    }

    @Test
    void logoutRequiresCsrfAndInvalidatesTheSession() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        MockHttpSession previous = session("student", 0);

        mvc.perform(post("/api/logout").session(previous))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        assertThat(previous.isInvalid()).isFalse();
        mvc.perform(post("/api/logout").session(previous).header(Const.CSRF_HEADER, "old-csrf"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        assertThat(previous.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/session"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    void unverifiedStudentCanRestoreSessionButCannotWriteOrReview() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        MockHttpSession previous = session("student", 1);
        mvc.perform(get("/api/auth/session").session(previous))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.authStatus").value(0))
                .andExpect(header().string(Const.CSRF_HEADER, "old-csrf"));
        mvc.perform(post("/api/item/publish").session(previous).header(Const.CSRF_HEADER, "old-csrf"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        mvc.perform(get("/api/notify/list").session(previous))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        mvc.perform(get("/api/admin/auth/pending").session(previous))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    void campusCodeRequiresTheCampusDomainAndFailsClosedWhenMailFails() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        MockHttpSession student = session("student", 0);
        mvc.perform(post("/api/auth/code").session(student).header(Const.CSRF_HEADER, "old-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentNo":"8204240199","campusEmail":"student@csu.edu.cn.example.test"}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        verifyNoInteractions(mail, redis);

        redisScriptResult(1L);
        doThrow(new MailSendException("test relay unavailable")).when(mail).send(any(SimpleMailMessage.class));
        mvc.perform(post("/api/auth/code").session(student).header(Const.CSRF_HEADER, "old-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentNo":"8204240199","campusEmail":"student@csu.edu.cn"}
                                """))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value(3002))
                .andExpect(jsonPath("$.data.code").doesNotHaveJsonPath());
    }

    @Test
    void verifiedCodeQueuesTheApplicationAndReviewNotifiesTheStudentOnce() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        given(users.submitCampusAuth(7L, "8204240199", "student@csu.edu.cn")).willReturn(1);
        redisScriptResult(1L);
        MockHttpSession student = session("student", 0);
        mvc.perform(post("/api/auth/code").session(student).header(Const.CSRF_HEADER, "old-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentNo":"8204240199","campusEmail":"student@csu.edu.cn"}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresIn").value(300))
                .andExpect(jsonPath("$.data.code").doesNotHaveJsonPath());
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("student@csu.edu.cn");
        var matcher = java.util.regex.Pattern.compile("\\b[0-9]{6}\\b").matcher(sent.getValue().getText());
        assertThat(matcher.find()).isTrue();

        mvc.perform(post("/api/auth/verify").session(student).header(Const.CSRF_HEADER, "old-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentNo":"8204240199","campusEmail":"student@csu.edu.cn","code":"%s"}
                                """.formatted(matcher.group())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.authPending").value(true));

        User reviewer = account("admin", 1, 1);
        reviewer.setId(8L);
        given(users.selectAuthStateById(8L)).willReturn(reviewer);
        given(users.reviewCampusAuth(7L, true, null)).willReturn(1, 0);
        given(notifications.insert(any(Notify.class))).willReturn(1);
        MockHttpSession admin = new MockHttpSession();
        admin.setAttribute(Const.SESSION_USER,
                new SessionUser(8L, "admin", "管理员", "admin", "本部", 1, 1));
        admin.setAttribute(Const.SESSION_CSRF, "admin-csrf");
        String review = """
                {"userId":7,"pass":true,"remark":"资料一致"}
                """;
        mvc.perform(post("/api/admin/auth/review").session(admin).header(Const.CSRF_HEADER, "admin-csrf")
                        .contentType(MediaType.APPLICATION_JSON).content(review))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.authStatus").value(1));
        mvc.perform(post("/api/admin/auth/review").session(admin).header(Const.CSRF_HEADER, "admin-csrf")
                        .contentType(MediaType.APPLICATION_JSON).content(review))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
        ArgumentCaptor<Notify> notice = ArgumentCaptor.forClass(Notify.class);
        verify(notifications).insert(notice.capture());
        assertThat(notice.getValue().getUserId()).isEqualTo(7L);
        assertThat(notice.getValue().getContent()).contains("资料一致");
    }

    private void redisScriptResult(Long result) {
        given(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), any(Object[].class))).willReturn(result);
    }

    @ParameterizedTest
    @CsvSource({"27001,28", "1,1", "-2,0"})
    void codeStatusReturnsRemainingSecondsForTheSessionStudent(long remainingMillis, int seconds) throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        given(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                eq(List.of("verify:cooldown:7")), any(Object[].class)))
                .willReturn(remainingMillis);
        mvc.perform(get("/api/auth/code").session(session("student", 0)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.resendAfter").value(seconds))
                .andExpect(jsonPath("$.data.code").doesNotHaveJsonPath());
        verifyNoInteractions(mail);
    }

    @Test
    void codeStatusDistinguishesUnavailableStorageFromAnExpiredCooldown() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("student", 1, 0));
        redisScriptResult(null);
        mvc.perform(get("/api/auth/code").session(session("student", 0)))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value(3002));
    }

    @Test
    void codeStatusRequiresAStudentSession() throws Exception {
        mvc.perform(get("/api/auth/code")).andExpect(status().isUnauthorized());
        given(users.selectAuthStateById(7L)).willReturn(account("club", 1, 1));
        mvc.perform(get("/api/auth/code").session(session("club", 1))).andExpect(status().isForbidden());
        verifyNoInteractions(redis, mail);
    }

    @Test
    void outdatedReviewSnapshotDoesNotDecideACurrentApplication() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("admin", 1, 1));
        given(users.reviewCampusAuth(15L, true, null)).willReturn(1);
        given(notifications.insert(any(Notify.class))).willReturn(1);

        mvc.perform(post("/api/admin/auth/review").session(session("admin", 1))
                        .header(Const.CSRF_HEADER, "old-csrf")
                        .header("X-Auth-Submitted-At", "2026-12-01T12:00:00")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":15,"pass":true,"remark":"先前的申请"}
                                """))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(2005));
        verifyNoInteractions(notifications);
    }

    @ParameterizedTest
    @CsvSource({"student", "club"})
    void onlyAdminsCanReadOrDecideItemReviews(String role) throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account(role, 1, 1));
        mvc.perform(get("/api/admin/item/pending").session(session(role, 1)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        mvc.perform(post("/api/admin/item/audit").session(session(role, 1))
                        .header(Const.CSRF_HEADER, "old-csrf").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemIds":[1],"pass":true}
                                """))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    void itemReviewRequiresAnExplicitDecisionAndReasonForRejection() throws Exception {
        given(users.selectAuthStateById(7L)).willReturn(account("admin", 1, 1));
        for (String body : List.of("{\"itemIds\":[1]}", "{\"itemIds\":[1],\"pass\":false}",
                "{\"itemIds\":[1,1],\"pass\":true}")) {
            mvc.perform(post("/api/admin/item/audit").session(session("admin", 1))
                            .header(Const.CSRF_HEADER, "old-csrf").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        }
    }

    private static User account(String role, int status, int authStatus) {
        User user = new User();
        user.setId(7L);
        user.setUsername("campuser");
        user.setRealName("校园用户");
        user.setPassword(DEMO_HASH);
        user.setRole(role);
        user.setCampus("新校区");
        user.setCreditScore(100);
        user.setStatus(status);
        user.setAuthStatus(authStatus);
        user.setAuthPending(0);
        return user;
    }

    private static MockHttpSession session(String role, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER,
                new SessionUser(7L, "campuser", "校园用户", role, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, "old-csrf");
        return session;
    }

    private static String loginBody(String username, String password, String role) {
        return """
                {"username":"%s","password":"%s","role":"%s"}
                """.formatted(username, password, role);
    }
}
