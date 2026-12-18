package com.csu.loop;

import com.csu.loop.entity.Notify;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 站内消息通知模块（B32 列表、B33 单条已读、B34 未读数、X04 全部已读）HTTP 层集成测试。
 *
 * <p>分层口径：只 mock 数据访问层（{@link UserMapper} / {@link NotifyMapper}），
 * {@code NotifyService} 走真实实现，因此「归属只认会话主体、越权统一 1003、筛选值白名单」这些
 * 必须由业务层保证的口径是端到端断言的。</p>
 *
 * <p>分页口径：PageHelper 的物理分页靠 MyBatis 插件拦截真实 SQL，对 Mockito mock 的 mapper 不会生效，
 * 服务里 {@code page.stream()} 会拿到空 Page。因此这里用 {@link #pagedRows} 手工把行灌进当前 Page 并设置
 * total —— 与真实拦截器的两步动作（{@code page.addAll(list)} + {@code page.setTotal(count)}）完全一致，
 * 从而既验证 VO 映射也验证分页出参，而不是退化成「只断言 mapper 被调用」。</p>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class NotifyApiTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_ID = 8L;
    private static final long NOTIFY_ID = 31L;
    private static final String CSRF = "notify-csrf";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private NotifyMapper notifications;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void givenVerifiedStudent() {
        givenStudent(USER_ID, 1);
    }

    /** 分页 ThreadLocal 不清理会跨用例串味（真实链路里由 PageAutoClose 拦截器负责收尾） */
    @AfterEach
    void clearPageThreadLocal() {
        PageHelper.clearPage();
    }

    // ------------------------------------------------------------------ B32

    @Test
    void listProjectsMyNotifiesWithTypeAndUnreadFilter() throws Exception {
        lenient().when(notifications.selectMyNotifies(eq(USER_ID), eq("order"), eq(0)))
                .thenAnswer(invocation -> pagedRows(List.of(
                        notifyRow(NOTIFY_ID, "order", 0, "收到新的流转申请"),
                        notifyRow(NOTIFY_ID + 1, "order", 0, "流转申请已确认"))));

        mvc.perform(get("/api/notify/list").session(session(USER_ID, 1))
                        .param("type", "order").param("isRead", "0").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list.length()").value(2))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.list[0].notifyId").value(31))
                .andExpect(jsonPath("$.data.list[0].title").value("收到新的流转申请"))
                .andExpect(jsonPath("$.data.list[0].notifyType").value("order"))
                .andExpect(jsonPath("$.data.list[0].isRead").value(0))
                .andExpect(jsonPath("$.data.list[0].createTime").exists())
                // 脱敏：入参/出参都不该出现收件人以外的账号信息
                .andExpect(jsonPath("$.data.list[0].userId").doesNotExist())
                .andExpect(jsonPath("$.data.list[0].requestKey").doesNotExist());

        // 归属只认会话主体：body/query 里夹带 userId 也影响不了 SQL 条件
        verify(notifications).selectMyNotifies(USER_ID, "order", 0);
    }

    @Test
    void listWithoutFiltersAsksForTheWholeInboxOfTheSessionUser() throws Exception {
        lenient().when(notifications.selectMyNotifies(anyLong(), any(), any()))
                .thenAnswer(invocation -> pagedRows(List.of(notifyRow(NOTIFY_ID, "system", 1, "系统公告"))));

        mvc.perform(get("/api/notify/list").session(session(USER_ID, 1)).param("userId", String.valueOf(OTHER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list.length()").value(1));

        verify(notifications).selectMyNotifies(USER_ID, null, null);
    }

    @Test
    void illegalTypeFilterIsRejectedWith1001InsteadOfSilentlyReturningAnEmptyPage() throws Exception {
        mvc.perform(get("/api/notify/list").session(session(USER_ID, 1)).param("type", "gossip"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(notifications);
    }

    @Test
    void illegalReadFlagIsRejectedWith1001() throws Exception {
        mvc.perform(get("/api/notify/list").session(session(USER_ID, 1)).param("isRead", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(notifications);
    }

    // ------------------------------------------------------------------ B33

    @Test
    void markReadUpdatesOnlyMyRowAndReturnsTheNewState() throws Exception {
        lenient().when(notifications.markRead(NOTIFY_ID, USER_ID)).thenReturn(1);

        mvc.perform(write("/api/notify/read", "{\"notifyId\":31}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.notifyId").value(31))
                .andExpect(jsonPath("$.data.isRead").value(1));

        verify(notifications).markRead(NOTIFY_ID, USER_ID);
    }

    @Test
    void markReadOnSomeoneElsesNotifyIsForbiddenWith1003() throws Exception {
        lenient().when(notifications.markRead(anyLong(), anyLong())).thenReturn(0);

        mvc.perform(write("/api/notify/read", "{\"notifyId\":31}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // SQL 里就带 user_id：越权与不存在走同一条更新语句，不做存在性区分
        verify(notifications).markRead(NOTIFY_ID, USER_ID);
    }

    @Test
    void markReadWithoutNotifyIdFailsValidationBeforeTouchingTheDatabase() throws Exception {
        mvc.perform(write("/api/notify/read", "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(notifications);
    }

    // ------------------------------------------------------------------ B34 / X04

    @Test
    void unreadCountIsScopedToTheSessionUser() throws Exception {
        lenient().when(notifications.countUnread(USER_ID)).thenReturn(7L);

        mvc.perform(get("/api/notify/unreadCount").session(session(USER_ID, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.unreadCount").value(7));

        verify(notifications).countUnread(USER_ID);
    }

    @Test
    void readAllReturnsTheUpdatedRowCountAndHonoursTheTypeNarrowing() throws Exception {
        lenient().when(notifications.markAllRead(USER_ID, "order")).thenReturn(3);

        mvc.perform(write("/api/notify/readAll?type=order", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.updated").value(3));

        verify(notifications).markAllRead(USER_ID, "order");
    }

    @Test
    void readAllWithoutTypeCoversTheWholeInbox() throws Exception {
        lenient().when(notifications.markAllRead(anyLong(), isNull())).thenReturn(5);

        mvc.perform(write("/api/notify/readAll", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(5));

        verify(notifications).markAllRead(USER_ID, null);
    }

    // ------------------------------------------------------------------ 鉴权边界

    @Test
    void anonymousCallerIsRejectedWith1002BeforeTheService() throws Exception {
        mvc.perform(get("/api/notify/list"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));

        verifyNoInteractions(notifications);
    }

    @Test
    void unverifiedStudentCannotReadTheInbox() throws Exception {
        givenStudent(USER_ID, 0);

        mvc.perform(get("/api/notify/list").session(session(USER_ID, 0)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(notifications);
    }

    @Test
    void writeWithoutCsrfTokenIsRejectedBeforeTheService() throws Exception {
        mvc.perform(post("/api/notify/read").session(session(USER_ID, 1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"notifyId\":31}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(notifications, never()).markRead(anyLong(), anyLong());
    }

    // ------------------------------------------------------------------ helpers

    /**
     * 模拟 PageHelper 物理分页拦截器的收尾动作：把行灌进当前 {@link Page} 并写 total。
     * 真实拦截器不在 Mockito mock 的 mapper 上生效，这里手工补齐，语义与之等价。
     */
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

    private static Notify notifyRow(long id, String type, int isRead, String title) {
        Notify notify = new Notify();
        notify.setId(id);
        notify.setUserId(USER_ID);
        notify.setTitle(title);
        notify.setContent(title + "：内容正文");
        notify.setNotifyType(type);
        notify.setIsRead(isRead);
        notify.setRefId(88L);
        notify.setCreateTime(LocalDateTime.of(2026, 12, 5, 10, 30));
        return notify;
    }

    /** 会话主体：LoginInterceptor 会用 UserMapper.selectAuthStateById 回库刷新 */
    private void givenStudent(long userId, int authStatus) {
        User user = new User();
        user.setId(userId);
        user.setUsername("user" + userId);
        user.setRealName("校园用户" + userId);
        user.setRole(Const.ROLE_STUDENT);
        user.setCampus("新校区");
        user.setCreditScore(100);
        user.setStatus(1);
        user.setAuthStatus(authStatus);
        user.setAuthPending(0);
        lenient().when(users.selectAuthStateById(userId)).thenReturn(user);
    }

    private static MockHttpSession session(long userId, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    /** 带会话与 CSRF 的写请求（操作人只来自会话，绝不来自 body） */
    private static MockHttpServletRequestBuilder write(String path, String body) {
        return post(path)
                .session(session(USER_ID, 1))
                .header(Const.CSRF_HEADER, CSRF)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
