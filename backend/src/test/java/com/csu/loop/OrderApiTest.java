package com.csu.loop;

import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.TradeMessage;
import com.csu.loop.entity.TradeThread;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.TradeThreadMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.OrderService;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 双模式流转模块（B08～B13、X10）HTTP 层集成测试。
 *
 * <p>分层口径：只 mock 数据访问层（ExchangeOrderMapper / ItemMapper / TradeThreadMapper 等），
 * OrderService 走真实实现，从而对「锁序、条件更新、安全解锁、幂等、并发」这些必须由业务层保证的口径
 * 做端到端断言；PageHelper 对 Mockito mock 的 mapper 不生效，故不断言库端分页 total。</p>
 *
 * <p>事务管理器与 Redis / 邮件一起 mock：测试环境无 MySQL / Redis，真实事务管理器会去取连接，
 * 沿用 {@code AuthApiTest} 既有样板把 {@code transactionManager} 置为 no-op。</p>
 *
 * <p>打桩统一用 {@code lenient()}：同一份 mock 要兼容不同实现分支的调用顺序，避免未使用打桩噪声；
 * 关键行为一律用 verify / InOrder 正面断言。</p>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class OrderApiTest {

    /** 发起方（主会话用户） */
    private static final long FROM_ID = 7L;
    /** 物品所有者 / to_user_id */
    private static final long OWNER_ID = 8L;
    /** 技能单交付方 service_provider_id */
    private static final long PROVIDER_ID = 9L;
    /** 与流转单无关的第三方 */
    private static final long OUTSIDER_ID = 11L;
    private static final long ITEM_ID = 101L;
    private static final long OFFER_ITEM_ID = 205L;
    private static final long ORDER_ID = 88L;
    private static final String CSRF = "order-csrf";
    private static final String REQUEST_KEY = "req-key-0001";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private OrderService orderService;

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

    /** 被 mock 成「库里那一行」的 exchange_order：回查与条件更新都读写它 */
    private ExchangeOrder row;

    /** 用可变行模拟 selectById 与两个条件更新的库端语义（预期状态不符返回 0，保证幂等/并发口径可测） */
    @BeforeEach
    void stubRowSemantics() {
        lenient().when(orders.selectById(anyLong())).thenAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            return row != null && Objects.equals(row.getId(), id) ? row : null;
        });
        lenient().when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Long id = invocation.getArgument(0);
                    Integer expected = invocation.getArgument(1);
                    Integer target = invocation.getArgument(2);
                    String closeReason = invocation.getArgument(3);
                    LocalDateTime finishTime = invocation.getArgument(4);
                    if (row == null || !Objects.equals(row.getId(), id)
                            || !Objects.equals(row.getOrderStatus(), expected)) {
                        return 0;
                    }
                    row.setOrderStatus(target);
                    if (closeReason != null) {
                        row.setCloseReason(closeReason);
                    }
                    if (finishTime != null) {
                        row.setFinishTime(finishTime);
                    }
                    return 1;
                });
        lenient().when(orders.updateServiceProgressConditionally(anyLong(), any(), any()))
                .thenAnswer(invocation -> {
                    Long id = invocation.getArgument(0);
                    Integer expected = invocation.getArgument(1);
                    Integer target = invocation.getArgument(2);
                    if (row == null || !Objects.equals(row.getId(), id)
                            || !Objects.equals(row.getServiceProgress(), expected)) {
                        return 0;
                    }
                    row.setServiceProgress(target);
                    return 1;
                });
    }

    // ---------------------------------------------------------------- B08 创建

    @Test
    void createDirectLocksBothItemsInAscendingIdOrder() throws Exception {
        givenStudent(FROM_ID, 1);
        givenItem(ITEM_ID, OWNER_ID, 1, "sell", null);
        givenItem(OFFER_ITEM_ID, FROM_ID, 1, "sell", null);
        givenInsertAssignsGeneratedKey(ORDER_ID);
        givenLockSucceeds(ITEM_ID);
        givenLockSucceeds(OFFER_ITEM_ID);

        mvc.perform(write("/api/order/create", FROM_ID, 1, createBody("exchange", "goods", REQUEST_KEY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderNo").isNotEmpty())
                .andExpect(jsonPath("$.data.orderStatus").value(0))
                .andExpect(jsonPath("$.data.lockedItems.length()").value(2))
                .andExpect(jsonPath("$.data.lockedItems[0]").value(101))
                .andExpect(jsonPath("$.data.lockedItems[1]").value(205));

        // 双物品必须按 ID 升序加锁：101 先于 205
        InOrder locking = inOrder(items);
        locking.verify(items).lockItemByOrder(ITEM_ID, ORDER_ID);
        locking.verify(items).lockItemByOrder(OFFER_ITEM_ID, ORDER_ID);
    }

    @Test
    void directRequestDeliversTheLeaveMessageAsAnOwnerNotification() throws Exception {
        givenStudent(FROM_ID, 1);
        givenItem(ITEM_ID, OWNER_ID, 1, "sell", null);
        givenItem(OFFER_ITEM_ID, FROM_ID, 1, "sell", null);
        givenInsertAssignsGeneratedKey(ORDER_ID);
        givenLockSucceeds(ITEM_ID);
        givenLockSucceeds(OFFER_ITEM_ID);

        mvc.perform(write("/api/order/create", FROM_ID, 1, createBody("exchange", "goods", REQUEST_KEY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // B08 message 不能再被静默丢弃：必须投递给物品所有者
        // 通知已改为「主事务提交后异步投递」（NotifySender#sendAfterCommit + @Async），
        // 因此这里用 Mockito timeout 等待异步线程完成，断言内容与同步时代完全一致。
        ArgumentCaptor<Notify> sent = ArgumentCaptor.forClass(Notify.class);
        verify(notifications, timeout(5000)).insert(sent.capture());
        Notify notify = sent.getValue();
        assertThat(notify.getUserId()).isEqualTo(OWNER_ID);
        assertThat(notify.getSenderId()).isEqualTo(FROM_ID);
        assertThat(notify.getNotifyType()).isEqualTo("order");
        assertThat(notify.getRefId()).isEqualTo(ORDER_ID);
        assertThat(notify.getTitle()).isEqualTo("收到新的流转申请");
        assertThat(notify.getContent()).contains("想换你的旧书");
        assertThat(notify.getRequestKey()).isEqualTo(REQUEST_KEY);
        assertThat(notify.getIsRead()).isZero();
    }

    @Test
    void repeatedRequestKeyReturnsTheSameOrderWithoutInsertingAgain() throws Exception {
        givenStudent(FROM_ID, 1);
        ExchangeOrder existing = orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 0, "goods", FROM_ID, OWNER_ID, null);
        existing.setOrderNo("CL2026120500009");
        lenient().when(orders.selectByRequestKey(FROM_ID, REQUEST_KEY)).thenReturn(existing);
        givenRow(existing);

        // body 故意夹带前端伪造的 userId：服务端必须只认会话主体
        String body = createBody("exchange", "goods", REQUEST_KEY).replaceFirst("\\{", "{\"userId\":999,");
        mvc.perform(write("/api/order/create", FROM_ID, 1, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderNo").value("CL2026120500009"));

        verify(orders, never()).insert(any(ExchangeOrder.class));
        verify(orders).selectByRequestKey(FROM_ID, REQUEST_KEY);
        verify(items, never()).lockItemByOrder(anyLong(), anyLong());
    }

    @Test
    void expiredUrgentWantedPostIsRejectedWith2016() throws Exception {
        givenStudent(FROM_ID, 1);
        givenItem(ITEM_ID, OWNER_ID, 1, "wanted", LocalDateTime.now().minusHours(2));
        givenItem(OFFER_ITEM_ID, FROM_ID, 1, "sell", null);

        mvc.perform(write("/api/order/create", FROM_ID, 1, createBody("exchange", "goods", REQUEST_KEY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2016));

        verify(orders, never()).insert(any(ExchangeOrder.class));
        verify(items, never()).lockItemByOrder(anyLong(), anyLong());
    }

    @Test
    void twentyConcurrentCreatesLeaveExactlyOneWinner() throws Exception {
        givenStudent(FROM_ID, 1);
        givenItem(ITEM_ID, OWNER_ID, 1, "sell", null);
        givenItem(OFFER_ITEM_ID, FROM_ID, 1, "sell", null);
        givenInsertAssignsGeneratedKey(ORDER_ID);

        // 101 是争抢热点：AtomicBoolean 保证全局只有一次锁成功；205 只有抢到 101 的线程才会走到
        AtomicBoolean firstLockWon = new AtomicBoolean(false);
        lenient().when(items.lockItemByOrder(anyLong(), anyLong())).thenAnswer(invocation -> {
            Long itemId = invocation.getArgument(0);
            if (!Long.valueOf(ITEM_ID).equals(itemId)) {
                return 1;
            }
            return firstLockWon.compareAndSet(false, true) ? 1 : 0;
        });

        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    // 每线程独立会话：LoginInterceptor 会回写 session，MockHttpSession 不是线程安全的
                    return mvc.perform(write("/api/order/create", FROM_ID, 1,
                                    createBody("exchange", "goods", REQUEST_KEY)))
                            .andReturn();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int ok = 0;
            int conflict = 0;
            int conflictWith2004 = 0;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                int httpStatus = result.getResponse().getStatus();
                JsonNode body = json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
                if (httpStatus == 200 && body.path("code").asInt() == 0) {
                    ok++;
                } else if (httpStatus == 409) {
                    conflict++;
                    if (body.path("code").asInt() == 2004) {
                        conflictWith2004++;
                    }
                }
            }
            assertThat(ok).as("20 线程并发锁单只能有一个赢家").isEqualTo(1);
            assertThat(conflict).as("其余 19 个请求必须是 HTTP 409").isEqualTo(19);
            assertThat(conflictWith2004).as("其余 19 个的 code 必须是 2004").isEqualTo(19);
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------- B09/B10/B11 状态机

    @Test
    void ownerConfirmMovesOrderToConfirmed() throws Exception {
        givenStudent(OWNER_ID, 1);
        ExchangeOrder order = orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 0, "goods", FROM_ID, OWNER_ID, null);
        order.setVerifyCode("482913");
        givenRow(order);

        mvc.perform(write("/api/order/confirm", OWNER_ID, 1, "{\"orderId\":88}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderStatus").value(1))
                // 前端按钮可见性完全依赖 actorRole：本次操作人就是 to_user_id
                .andExpect(jsonPath("$.data.actorRole").value("to"))
                .andExpect(jsonPath("$.data.verifyCode").doesNotHaveJsonPath());

        verify(orders).updateStatusConditionally(ORDER_ID, 0, 1, null, null);
        assertThat(row.getOrderStatus()).isEqualTo(1);
    }

    @Test
    void cancelReleasesBothLockedItemsExactlyOnce() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 1, "goods", FROM_ID, OWNER_ID, null));
        lenient().when(items.unlockItemByOrder(anyLong(), anyLong())).thenReturn(1);

        mvc.perform(write("/api/order/cancel", FROM_ID, 1, "{\"orderId\":88,\"reason\":\"时间冲突\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderStatus").value(4))
                .andExpect(jsonPath("$.data.closeReason").value("时间冲突"));

        verify(orders).updateStatusConditionally(ORDER_ID, 1, 4, "时间冲突", null);
        // 两件物品各解锁一次，且必须带本单归属（lock_kind='order' AND lock_ref_id=orderId）
        verify(items, times(1)).unlockItemByOrder(ITEM_ID, ORDER_ID);
        verify(items, times(1)).unlockItemByOrder(OFFER_ITEM_ID, ORDER_ID);
        assertThat(row.getOrderStatus()).isEqualTo(4);
    }

    @Test
    void finishMovesPendingMeetOrderToCompleted() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 2, "goods", FROM_ID, OWNER_ID, null));
        lenient().when(items.finishItemsByOrder(ORDER_ID)).thenReturn(1);

        mvc.perform(write("/api/order/finish", FROM_ID, 1, "{\"orderId\":88}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderStatus").value(3))
                .andExpect(jsonPath("$.data.finishTime").isNotEmpty());

        verify(orders).updateStatusConditionally(eq(ORDER_ID), eq(2), eq(3), any(), any());
        verify(items).finishItemsByOrder(ORDER_ID);
        assertThat(row.getFinishTime()).isNotNull();
    }

    @Test
    void finishRejectsSkillOrderWhenServiceDeliveryIsNotConfirmed() throws Exception {
        givenStudent(FROM_ID, 1);
        ExchangeOrder skillOrder = orderRow(ORDER_ID, ITEM_ID, null, 2, "skill", FROM_ID, OWNER_ID, PROVIDER_ID);
        skillOrder.setServiceProgress(1);
        givenRow(skillOrder);

        mvc.perform(write("/api/order/finish", FROM_ID, 1, "{\"orderId\":88}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(orders, never()).updateStatusConditionally(eq(ORDER_ID), eq(2), eq(3), any(), any());
        verify(items, never()).finishItemsByOrder(anyLong());
        assertThat(row.getOrderStatus()).isEqualTo(2);
    }

    @Test
    void createFromQuoteLeavesNotificationAndThreadUpdateToConversationAccept() {
        givenItem(ITEM_ID, OWNER_ID, 1, "sell", null);
        givenInsertAssignsGeneratedKey(ORDER_ID);
        givenLockSucceeds(ITEM_ID);

        TradeThread thread = new TradeThread();
        thread.setId(55L);
        thread.setItemId(ITEM_ID);
        thread.setInitiatorId(FROM_ID);
        thread.setOwnerId(OWNER_ID);

        TradeMessage quote = new TradeMessage();
        quote.setId(900L);
        quote.setSenderId(FROM_ID);
        quote.setSettlement("cash");
        quote.setDealPrice(new java.math.BigDecimal("88.00"));

        SessionUser actor = new SessionUser(OWNER_ID, "owner", "物品所有者", Const.ROLE_STUDENT, "新校区", 1, 1);
        var summary = orderService.createFromQuote(thread, quote, actor);

        assertThat(summary.getOrderId()).isEqualTo(ORDER_ID);
        verify(items).lockItemByOrder(ITEM_ID, ORDER_ID);
        verifyNoInteractions(threads, notifications);
    }

    // ------------------------------------------------------------ X10 技能互助

    @Test
    void skillProgressAdvancesFromSubmitToConfirm() throws Exception {
        givenStudent(PROVIDER_ID, 1);
        givenStudent(FROM_ID, 1);
        givenRow(orderRow(ORDER_ID, ITEM_ID, null, 1, "skill", FROM_ID, OWNER_ID, PROVIDER_ID));

        mvc.perform(write("/api/order/skill/complete", PROVIDER_ID, 1, "{\"orderId\":88,\"action\":\"submit\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.serviceProgress").value(1))
                .andExpect(jsonPath("$.data.actorRole").value("provider"));
        verify(orders).updateServiceProgressConditionally(ORDER_ID, 0, 1);

        mvc.perform(write("/api/order/skill/complete", FROM_ID, 1, "{\"orderId\":88,\"action\":\"confirm\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.serviceProgress").value(2))
                .andExpect(jsonPath("$.data.actorRole").value("from"));
        verify(orders).updateServiceProgressConditionally(ORDER_ID, 1, 2);

        assertThat(row.getServiceProgress()).isEqualTo(2);
    }

    // ------------------------------------------------------- B12/B13 查询与越权

    @Test
    void myOrdersReturnsTheCallersPageShell() throws Exception {
        givenStudent(FROM_ID, 1);
        lenient().when(orders.selectMyOrders(anyLong(), any())).thenReturn(new ArrayList<>(List.of(
                orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 1, "goods", FROM_ID, OWNER_ID, null))));

        mvc.perform(get("/api/order/my").session(session(FROM_ID, 1))
                        .param("page", "1").param("pageSize", "12").param("orderStatus", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list").isArray())
                .andExpect(jsonPath("$.data.page").value(1));
    }

    @Test
    void outsiderCannotReadDetailAndDetailNeverExposesVerifyCode() throws Exception {
        givenStudent(OUTSIDER_ID, 1);
        givenStudent(FROM_ID, 1);
        ExchangeOrder order = orderRow(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, 1, "goods", FROM_ID, OWNER_ID, null);
        order.setVerifyCode("482913");
        givenRow(order);

        mvc.perform(get("/api/order/detail").session(session(OUTSIDER_ID, 1)).param("orderId", "88"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mvc.perform(get("/api/order/detail").session(session(FROM_ID, 1)).param("orderId", "88"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.actorRole").value("from"))
                .andExpect(jsonPath("$.data.verifyCode").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.verifyExpiresAt").doesNotHaveJsonPath());
    }

    @Test
    void unverifiedStudentCannotReadMyOrders() throws Exception {
        givenStudent(FROM_ID, 0);

        mvc.perform(get("/api/order/my").session(session(FROM_ID, 0)).param("page", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(orders, items);
    }

    @Test
    void writeRequestWithoutOrWithForgedCsrfTokenIsRejectedBeforeTheService() throws Exception {
        givenStudent(FROM_ID, 1);
        String body = createBody("exchange", "goods", REQUEST_KEY);

        mvc.perform(post("/api/order/create").session(session(FROM_ID, 1))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mvc.perform(post("/api/order/create").session(session(FROM_ID, 1))
                        .header(Const.CSRF_HEADER, "forged-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(orders, items);
    }

    // ------------------------------------------------------------------ helpers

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

    private void givenItem(long itemId, long ownerId, int status, String listingKind, LocalDateTime urgentUntil) {
        lenient().when(items.selectById(itemId)).thenReturn(item(itemId, ownerId, status, listingKind, urgentUntil));
    }

    private void givenLockSucceeds(long itemId) {
        lenient().when(items.lockItemByOrder(itemId, ORDER_ID)).thenReturn(1);
    }

    /** 模拟数据库 useGeneratedKeys：只补主键，orderNo / 时间等必须由业务实现自己产出 */
    private void givenInsertAssignsGeneratedKey(long orderId) {
        lenient().when(orders.insert(any(ExchangeOrder.class))).thenAnswer(invocation -> {
            ExchangeOrder record = invocation.getArgument(0);
            if (record.getId() == null) {
                record.setId(orderId);
            }
            row = record;
            return 1;
        });
    }

    private void givenRow(ExchangeOrder order) {
        this.row = order;
    }

    private static Item item(long id, long ownerId, int status, String listingKind, LocalDateTime urgentUntil) {
        Item item = new Item();
        item.setId(id);
        item.setOwnerId(ownerId);
        item.setStatus(status);
        item.setIsDeleted(0);
        item.setListingKind(listingKind);
        item.setUrgentUntil(urgentUntil);
        item.setTradeMode("exchange");
        return item;
    }

    private static ExchangeOrder orderRow(long id, long itemId, Long offerItemId, int orderStatus, String settlement,
                                         long fromUserId, long toUserId, Long serviceProviderId) {
        ExchangeOrder order = new ExchangeOrder();
        order.setId(id);
        order.setOrderNo("CL2026120500001");
        order.setItemId(itemId);
        order.setOfferItemId(offerItemId);
        order.setOrderStatus(orderStatus);
        order.setSettlement(settlement);
        order.setTradeMode("skill".equals(settlement) ? "consign" : "exchange");
        order.setFromUserId(fromUserId);
        order.setToUserId(toUserId);
        order.setServiceProviderId(serviceProviderId);
        order.setServiceProgress("skill".equals(settlement) ? 0 : null);
        order.setCreateTime(LocalDateTime.now());
        return order;
    }

    private static MockHttpSession session(long userId, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    /** 带会话与 CSRF 的写请求（操作人只来自会话，绝不来自 body） */
    private static MockHttpServletRequestBuilder write(String path, long userId, int authStatus, String body) {
        return post(path)
                .session(session(userId, authStatus))
                .header(Const.CSRF_HEADER, CSRF)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String createBody(String tradeMode, String settlement, String requestKey) {
        return """
                {"itemId":101,"offerItemId":205,"tradeMode":"%s","settlement":"%s","message":"想换你的旧书","requestKey":"%s"}
                """.formatted(tradeMode, settlement, requestKey);
    }
}
