package com.csu.loop;

import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.TradeThreadMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.NotifySender;
import com.csu.loop.util.Const;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.vo.SessionUser;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 站内通知的「绝不回滚主业务」隔离性验证（修正 04-07 记录的二期遗留风险）。
 *
 * <p>本类用真实 {@code OrderService} + 真实 {@link NotifySender}（{@code @Async("asyncExecutor")} 生效），
 * 只把数据访问层替换成 mock，从而能对三件必须成立的事端到端断言：</p>
 * <ol>
 *   <li><b>通知落库抛异常时 B08 建单仍然成功</b>（HTTP 200 / code 0，且订单确实 insert 了）；</li>
 *   <li><b>通知落库发生在 {@code loop-async-*} 线程</b>——即与请求线程不是同一条线程、同一连接，
 *       物理上不可能参与主事务的提交或回滚（这是「异步隔离」的实证，而不只是代码里写了 @Async）；</li>
 *   <li><b>{@code sendAfterCommit} 的提交后回调 / 无事务兜底两条路径都能到达 @Async 代理</b>，
 *       不会退化成同步自调用。</li>
 * </ol>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class NotifyAsyncIsolationTest {

    private static final long FROM_ID = 7L;
    private static final long OWNER_ID = 8L;
    private static final long ITEM_ID = 101L;
    private static final long OFFER_ITEM_ID = 205L;
    private static final long ORDER_ID = 88L;
    private static final String CSRF = "notify-async-csrf";
    private static final String REQUEST_KEY = "async-req-key-0001";

    /** AsyncConfig 里 asyncExecutor 的线程名前缀 */
    private static final String ASYNC_THREAD_PREFIX = "loop-async-";

    @Autowired
    private MockMvc mvc;

    /** 真实投递出口：本类验证的就是它的隔离语义，绝不能替换成 mock */
    @Autowired
    private NotifySender notifySender;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private ExchangeOrderMapper orders;

    @MockitoBean
    private ItemMapper items;

    @MockitoBean
    private TradeThreadMapper threads;

    @MockitoBean
    private NotifyMapper notifications;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void givenCreatableOrder() {
        givenStudent(FROM_ID, 1);
        givenItem(ITEM_ID, OWNER_ID, 1, "sell", null);
        givenItem(OFFER_ITEM_ID, FROM_ID, 1, "sell", null);
        lenient().when(orders.insert(any(ExchangeOrder.class))).thenAnswer(invocation -> {
            ExchangeOrder record = invocation.getArgument(0);
            if (record.getId() == null) {
                record.setId(ORDER_ID);
            }
            return 1;
        });
        lenient().when(items.lockItemByOrder(anyLong(), anyLong())).thenReturn(1);
    }

    // ------------------------------------------------------------------ 隔离性

    @Test
    void notificationFailureNeverBreaksB08OrderCreation() throws Exception {
        // 模拟 notify 表不可用：写入直接抛异常
        lenient().when(notifications.insert(any(Notify.class)))
                .thenThrow(new RuntimeException("notify table is down"));

        mvc.perform(createRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88));

        // 主业务照常落库，通知异常被完全吞掉（不抛给主事务、不触发回滚）
        verify(orders).insert(any(ExchangeOrder.class));
    }

    @Test
    void notificationDeliveryRunsOffTheRequestThread() throws Exception {
        AtomicReference<String> deliveryThread = new AtomicReference<>();
        lenient().when(notifications.insert(any(Notify.class))).thenAnswer(invocation -> {
            deliveryThread.set(Thread.currentThread().getName());
            return 1;
        });

        mvc.perform(createRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        awaitDelivery(deliveryThread);
        assertThat(deliveryThread.get())
                .as("通知必须落在 asyncExecutor 的线程上，才能与主事务物理隔离")
                .startsWith(ASYNC_THREAD_PREFIX)
                .isNotEqualTo(Thread.currentThread().getName());
    }

    @Test
    void deliveryKeepsWorkingAfterAFailedDelivery() throws Exception {
        // 第一次投递失败 ⇒ 第二次（同一进程内的后续业务节点）仍必须能正常投递
        AtomicReference<String> secondDeliveryThread = new AtomicReference<>();
        lenient().when(notifications.insert(any(Notify.class)))
                .thenThrow(new RuntimeException("first delivery fails"))
                .thenAnswer(invocation -> {
                    secondDeliveryThread.set(Thread.currentThread().getName());
                    return 1;
                });

        mvc.perform(createRequest()).andExpect(status().isOk());
        mvc.perform(createRequest()).andExpect(status().isOk());

        awaitDelivery(secondDeliveryThread);
    }

    // ------------------------------------------------------------------ 投递出口单测

    @Test
    void safeDeliverReportsTheOutcomeInsteadOfThrowing() {
        Notify notify = NotifyTemplates.orderConfirmed(OWNER_ID, FROM_ID, ORDER_ID, "CL2026120500001");

        lenient().when(notifications.insert(any(Notify.class))).thenReturn(1);
        assertThat(notifySender.safeDeliver(notify)).isTrue();

        lenient().when(notifications.insert(any(Notify.class))).thenThrow(new IllegalStateException("db down"));
        assertThatCode(() -> assertThat(notifySender.safeDeliver(notify)).isFalse())
                .as("通知投递失败只记 warn 日志，绝不向上抛")
                .doesNotThrowAnyException();

        // 连"通知对象本身不完整"也要兜底，不把 NPE 抛回调用方
        assertThat(notifySender.safeDeliver(null)).isFalse();
        Notify noReceiver = NotifyTemplates.orderConfirmed(null, FROM_ID, ORDER_ID, "CL2026120500001");
        assertThat(notifySender.safeDeliver(noReceiver)).isFalse();
    }

    @Test
    void sendAfterCommitWithoutAnActiveTransactionStillReachesTheAsyncProxy() throws Exception {
        AtomicReference<String> deliveryThread = new AtomicReference<>();
        lenient().when(notifications.insert(any(Notify.class))).thenAnswer(invocation -> {
            deliveryThread.set(Thread.currentThread().getName());
            return 1;
        });

        // 直接在无事务上下文里调用：走 dispatch 兜底分支，必须仍由 @Async 代理承接
        notifySender.sendAfterCommit(NotifyTemplates.orderFinished(OWNER_ID, FROM_ID, ORDER_ID, "CL2026120500001"));

        awaitDelivery(deliveryThread);
        assertThat(deliveryThread.get()).startsWith(ASYNC_THREAD_PREFIX);
    }

    // ------------------------------------------------------------------ helpers

    private static void awaitDelivery(AtomicReference<String> deliveryThread) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (deliveryThread.get() == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertThat(deliveryThread.get()).as("通知投递未在 5 秒内完成").isNotNull();
    }

    private MockHttpServletRequestBuilder createRequest() {
        return post("/api/order/create")
                .session(session(FROM_ID, 1))
                .header(Const.CSRF_HEADER, CSRF)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"itemId":101,"offerItemId":205,"tradeMode":"exchange","settlement":"goods",\
                        "message":"想换你的旧书","requestKey":"%s"}
                        """.formatted(REQUEST_KEY));
    }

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

    private void givenItem(long itemId, long ownerId, int status, String listingKind, LocalDateTime urgentUntil) {
        Item item = new Item();
        item.setId(itemId);
        item.setOwnerId(ownerId);
        item.setStatus(status);
        item.setIsDeleted(0);
        item.setListingKind(listingKind);
        item.setUrgentUntil(urgentUntil);
        item.setTradeMode("exchange");
        item.setTitle("旧书");
        lenient().when(items.selectById(itemId)).thenReturn(item);
    }

    private static MockHttpSession session(long userId, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }
}
