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
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPort;
import com.csu.loop.util.AppointRule;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
 * 预约面交与扫码核销（B29／B30／B31）HTTP 层集成测试。
 *
 * <p>分层口径与 {@code OrderApiTest} 一致：只 mock 数据访问层（ExchangeOrderMapper / ItemMapper /
 * NotifyMapper / UserMapper）与外部设施（Redis / 邮件 / 事务管理器），AppointService 与 OrderService
 * 走真实实现，从而对「版本 CAS、令牌轮换、旧码失效、技能前置、幂等重扫、信用钩子次数」这些
 * 必须由业务层保证的口径做端到端断言。</p>
 *
 * <p>本类注册了 {@link CreditPort} 的 mock，用来**断言钩子调用次数与事件内容**；
 * 「容器里完全没有 CreditPort 时接口照常成功」由 {@code AppointCreditFallbackTest} 单独证明。</p>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class AppointApiTest {

    private static final long FROM_ID = 7L;
    private static final long OWNER_ID = 8L;
    private static final long OUTSIDER_ID = 11L;
    private static final long ITEM_ID = 101L;
    private static final long OFFER_ITEM_ID = 205L;
    private static final long ORDER_ID = 88L;
    private static final String CSRF = "appoint-csrf";
    private static final String PLACE = "图书馆正门";
    /** 当前版本有效令牌（32 位十六进制） */
    private static final String CURRENT_CODE = "0123456789abcdef0123456789abcdef";
    /** 上一版本已作废令牌 */
    private static final String STALE_CODE = "fedcba9876543210fedcba9876543210";

    @Autowired
    private MockMvc mvc;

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
    private CreditPort creditPort;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    /** 被 mock 成「库里那一行」的 exchange_order */
    private ExchangeOrder row;

    @BeforeEach
    void stubRowSemantics() {
        lenient().when(orders.selectById(anyLong())).thenAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            return row != null && Objects.equals(row.getId(), id) ? row : null;
        });
        lenient().when(orders.selectByVerifyCode(anyString())).thenAnswer(invocation -> {
            String code = invocation.getArgument(0);
            return row != null && code != null && code.equals(row.getVerifyCode()) ? row : null;
        });
        lenient().when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Long id = invocation.getArgument(0);
                    Integer expected = invocation.getArgument(1);
                    Integer target = invocation.getArgument(2);
                    String closeReason = invocation.getArgument(3);
                    LocalDateTime finishTime = invocation.getArgument(4);
                    if (!matchesRow(id) || !Objects.equals(row.getOrderStatus(), expected)) {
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
        // 预约 CAS：WHERE id=? AND order_status=? AND appoint_version=?
        lenient().when(orders.updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                        any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Long id = invocation.getArgument(0);
                    Integer expectedStatus = invocation.getArgument(1);
                    Integer targetStatus = invocation.getArgument(2);
                    Integer expectedVersion = invocation.getArgument(3);
                    Integer targetVersion = invocation.getArgument(4);
                    if (!matchesRow(id)
                            || !Objects.equals(row.getOrderStatus(), expectedStatus)
                            || !Objects.equals(row.getAppointVersion(), expectedVersion)) {
                        return 0;
                    }
                    row.setOrderStatus(targetStatus);
                    row.setAppointVersion(targetVersion);
                    row.setAppointTime(invocation.getArgument(5));
                    row.setAppointPlace(invocation.getArgument(6));
                    row.setVerifyCode(invocation.getArgument(7));
                    row.setVerifyExpiresAt(invocation.getArgument(8));
                    return 1;
                });
    }

    private boolean matchesRow(Long id) {
        return row != null && Objects.equals(row.getId(), id);
    }

    // ------------------------------------------------------------- B29 预约/改约

    @Test
    void firstAppointMovesConfirmedOrderToPendingMeetAndStoresFreshToken() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(1, 0, null, null, null));
        String appointTime = tomorrowAt(18, 0);

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(appointTime, PLACE, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderStatus").value(2))
                .andExpect(jsonPath("$.data.appointVersion").value(1))
                .andExpect(jsonPath("$.data.appointPlace").value(PLACE))
                .andExpect(jsonPath("$.data.appointTime").isNotEmpty())
                // 详情 VO 永不回传核销令牌
                .andExpect(jsonPath("$.data.verifyCode").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.verifyExpiresAt").doesNotHaveJsonPath());

        // 一条 CAS 同时完成：状态 1 -> 2、版本 0 -> 1、写入新令牌与 24h 有效期
        verify(orders).updateAppointConditionally(eq(ORDER_ID), eq(1), eq(2), eq(0), eq(1),
                any(LocalDateTime.class), eq(PLACE), anyString(), any(LocalDateTime.class));
        assertThat(row.getOrderStatus()).isEqualTo(2);
        assertThat(row.getAppointVersion()).isEqualTo(1);
        assertThat(row.getVerifyCode()).hasSize(32);
        assertThat(row.getAppointTime()).isEqualTo(parse(appointTime));
        assertThat(row.getVerifyExpiresAt()).isEqualTo(parse(appointTime).plusHours(AppointRule.TIMEOUT_HOURS));

        // 预约成功投递一条「给对方」的站内通知，且不改动信用分
        // 通知已改为「主事务提交后异步投递」（NotifySender#sendAfterCommit + @Async），故用 timeout 等待
        ArgumentCaptor<Notify> sent = ArgumentCaptor.forClass(Notify.class);
        verify(notifications, timeout(5000)).insert(sent.capture());
        assertThat(sent.getValue().getUserId()).isEqualTo(OWNER_ID);
        assertThat(sent.getValue().getSenderId()).isEqualTo(FROM_ID);
        assertThat(sent.getValue().getRefId()).isEqualTo(ORDER_ID);
        assertThat(sent.getValue().getContent()).contains(PLACE).contains("V1");
        verifyNoInteractions(creditPort);
    }

    @Test
    void reAppointRotatesToVersionTwoAndThePreviousCodeFallsTo2011() throws Exception {
        givenStudent(FROM_ID, 1);
        givenStudent(OWNER_ID, 1);
        String oldTime = tomorrowAt(10, 0);
        givenRow(goodsOrder(2, 1, STALE_CODE, oldTime, AppointRule.expiresAt(parse(oldTime))));
        String newTime = tomorrowAt(20, 30);

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(newTime, "二食堂门口", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value(2))
                .andExpect(jsonPath("$.data.appointVersion").value(2))
                .andExpect(jsonPath("$.data.appointPlace").value("二食堂门口"));

        assertThat(row.getAppointVersion()).isEqualTo(2);
        assertThat(row.getVerifyCode()).hasSize(32).isNotEqualTo(STALE_CODE);
        String freshCode = row.getVerifyCode();

        // 旧版本二维码立即失效：据旧令牌反查不到本单 -> 2011
        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(STALE_CODE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2011));
        verify(orders, never()).updateStatusConditionally(eq(ORDER_ID), eq(2), eq(3), any(), any());

        // 新版本令牌可用
        mvc.perform(write("/api/order/verify", OWNER_ID, 1, verifyBody(freshCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderStatus").value(3))
                .andExpect(jsonPath("$.data.alreadyVerified").value(false));
    }

    @Test
    void staleExpectedVersionIsRejectedWith2017BeforeAnyWrite() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(1, 3, CURRENT_CODE, tomorrowAt(9, 0), null));

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0), PLACE, 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        verify(orders, never()).updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any());
        verifyNoInteractions(notifications);
    }

    @Test
    void concurrentAppointThatLosesTheCasAlsoGets2017() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(1, 0, null, null, null));
        // 模拟「读版本之后、写之前被对方抢先改约」：CAS 影响行数 0
        lenient().when(orders.updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any())).thenReturn(0);

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0), PLACE, 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        assertThat(row.getOrderStatus()).isEqualTo(1);
        assertThat(row.getAppointVersion()).isZero();
    }

    @Test
    void unconfirmedSkillDeliveryBlocksAppointWith2005() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(skillOrder(1, 0, null, null, null, 1));

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0), PLACE, 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(orders, never()).updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any());
    }

    @Test
    void appointRejectsIllegalTimeAndPlaceWith1001() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(1, 0, null, null, null));

        // 非整点/半点
        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0).replace(":00:00", ":15:00"), PLACE, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        // 早于当前时刻
        mvc.perform(write("/api/order/appoint", FROM_ID, 1,
                        appointBody(LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusDays(1)
                                .withHour(10).withMinute(0).withSecond(0).format(DateUtil.DATETIME_FMT), PLACE, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        // 地点超长（schema varchar(50)）
        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0), "校".repeat(51), 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        // 时间格式非法
        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody("明天下午六点", PLACE, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verify(orders, never()).updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any());
    }

    @Test
    void closedOrdersCannotBeAppointedOrQueriedForQrCode() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(4, 1, CURRENT_CODE, tomorrowAt(10, 0), null));

        mvc.perform(write("/api/order/appoint", FROM_ID, 1, appointBody(tomorrowAt(18, 0), PLACE, 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2012));

        mvc.perform(get("/api/order/qrcode").session(session(FROM_ID, 1)).param("orderId", "88"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2012));
    }

    // ----------------------------------------------------------------- B31 取码

    @Test
    void bothParticipantsCanReadTheCurrentCodeWhileDetailNeverExposesIt() throws Exception {
        givenStudent(FROM_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));

        for (long participant : new long[]{FROM_ID, OWNER_ID}) {
            givenStudent(participant, 1);
            mvc.perform(get("/api/order/qrcode").session(session(participant, 1)).param("orderId", "88"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.orderId").value(88))
                    .andExpect(jsonPath("$.data.verifyCode").value(CURRENT_CODE))
                    .andExpect(jsonPath("$.data.appointVersion").value(1))
                    .andExpect(jsonPath("$.data.expiresAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.qrImageUrl").value(org.hamcrest.Matchers.startsWith("data:image/png;base64,")));
        }

        // 详情接口仍然绝不回传令牌
        mvc.perform(get("/api/order/detail").session(session(FROM_ID, 1)).param("orderId", "88"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointVersion").value(1))
                .andExpect(jsonPath("$.data.verifyCode").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.verifyExpiresAt").doesNotHaveJsonPath());
    }

    @Test
    void qrCodeWithoutAppointmentIsRejectedWith2005() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(goodsOrder(1, 0, null, null, null));

        mvc.perform(get("/api/order/qrcode").session(session(FROM_ID, 1)).param("orderId", "88"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        mvc.perform(get("/api/order/qrcode").session(session(FROM_ID, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    // ----------------------------------------------------------------- B30 核销

    @Test
    void verifyCompletesOrderFinishesItemsAndFiresTheCreditHookOnce() throws Exception {
        givenStudent(OWNER_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));

        mvc.perform(write("/api/order/verify", OWNER_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.orderStatus").value(3))
                .andExpect(jsonPath("$.data.finishTime").isNotEmpty())
                .andExpect(jsonPath("$.data.alreadyVerified").value(false));

        verify(orders).updateStatusConditionally(eq(ORDER_ID), eq(2), eq(3), any(), any(LocalDateTime.class));
        verify(items).finishItemsByOrder(ORDER_ID);

        ArgumentCaptor<CreditEvent> event = ArgumentCaptor.forClass(CreditEvent.class);
        verify(creditPort).onOrderCompleted(event.capture());
        assertThat(event.getValue().orderId()).isEqualTo(ORDER_ID);
        assertThat(event.getValue().fromUserId()).isEqualTo(FROM_ID);
        assertThat(event.getValue().toUserId()).isEqualTo(OWNER_ID);
        assertThat(event.getValue().reasonType()).isEqualTo(CreditEvent.REASON_FINISH);
        assertThat(event.getValue().eventKeyFor(FROM_ID)).isEqualTo("finish:order:88:user:7");
        verify(creditPort, never()).onOrderBreached(any());
        assertThat(row.getOrderStatus()).isEqualTo(3);
    }

    @Test
    void rescanningTheCurrentCodeOnACompletedOrderIsIdempotentAndNeverDoubleCounts() throws Exception {
        givenStudent(FROM_ID, 1);
        LocalDateTime firstFinish = LocalDateTime.of(2026, 12, 1, 18, 5, 0);
        ExchangeOrder completed = goodsOrder(3, 1, CURRENT_CODE, tomorrowAt(18, 0), null);
        completed.setFinishTime(firstFinish);
        givenRow(completed);

        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderStatus").value(3))
                .andExpect(jsonPath("$.data.alreadyVerified").value(true))
                .andExpect(jsonPath("$.data.finishTime").value(org.hamcrest.Matchers.containsString("2026-12-01")));

        // 幂等：不再改状态、不再核销物品、不再重复投递信用事件
        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
        verify(items, never()).finishItemsByOrder(anyLong());
        verify(creditPort, never()).onOrderCompleted(any());
        assertThat(row.getFinishTime()).isEqualTo(firstFinish);
    }

    @Test
    void unconfirmedSkillDeliveryBlocksVerifyWith2005() throws Exception {
        givenStudent(FROM_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(skillOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime)), 1));

        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
        verifyNoInteractions(creditPort);
    }

    @Test
    void skillOrderThatNeverAppointedCannotBeVerified() throws Exception {
        givenStudent(FROM_ID, 1);
        givenRow(skillOrder(1, 0, CURRENT_CODE, null, null, 2));

        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
    }

    @Test
    void unknownOrExpiredOrBreachedCodeIsRejected() throws Exception {
        givenStudent(FROM_ID, 1);

        // 令牌查不到 -> 2011
        givenRow(goodsOrder(2, 1, CURRENT_CODE, tomorrowAt(18, 0), null));
        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody("ffffffffffffffffffffffffffffffff")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2011));

        // 已过 24h 有效期 -> 2011
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime,
                LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusMinutes(1)));
        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2011));

        // 已违约关闭 -> 2012
        givenRow(goodsOrder(5, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));
        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2012));

        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
        verifyNoInteractions(creditPort);
    }

    @Test
    void pastedQrPayloadIsToleratedByTheVerifyEndpoint() throws Exception {
        givenStudent(FROM_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));

        String payload = "campus-loop://order/verify?orderId=88&version=1&code=" + CURRENT_CODE;
        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderStatus").value(3));
    }

    // --------------------------------------------------------------- 权限与越权

    @Test
    void outsiderCannotAppointFetchCodeOrVerify() throws Exception {
        givenStudent(OUTSIDER_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));

        mvc.perform(write("/api/order/appoint", OUTSIDER_ID, 1, appointBody(tomorrowAt(19, 0), PLACE, 1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mvc.perform(get("/api/order/qrcode").session(session(OUTSIDER_ID, 1)).param("orderId", "88"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mvc.perform(write("/api/order/verify", OUTSIDER_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(creditPort);
    }

    @Test
    void unverifiedStudentIsBlockedBeforeTheServiceAndForgedCsrfIsRejected() throws Exception {
        givenStudent(FROM_ID, 0);
        givenRow(goodsOrder(1, 0, null, null, null));

        mvc.perform(write("/api/order/appoint", FROM_ID, 0, appointBody(tomorrowAt(18, 0), PLACE, 0)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mvc.perform(post("/api/order/appoint").session(session(FROM_ID, 1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(appointBody(tomorrowAt(18, 0), PLACE, 0)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(orders, never()).updateAppointConditionally(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any());
    }

    @Test
    void aSecondConcurrentVerifyFallsBackToTheIdempotentResultInsteadOfAnError() throws Exception {
        givenStudent(FROM_ID, 1);
        String appointTime = tomorrowAt(18, 0);
        givenRow(goodsOrder(2, 1, CURRENT_CODE, appointTime, AppointRule.expiresAt(parse(appointTime))));
        // 模拟「另一终端已抢先核销」：CAS 影响行数 0，但回查时订单已是 3 且已带首次完成时间
        LocalDateTime firstFinish = LocalDateTime.of(2026, 12, 2, 18, 1, 0);
        lenient().when(orders.updateStatusConditionally(eq(ORDER_ID), eq(2), eq(3), any(), any(LocalDateTime.class)))
                .thenAnswer(invocation -> {
                    row.setOrderStatus(3);
                    row.setFinishTime(firstFinish);
                    return 0;
                });

        mvc.perform(write("/api/order/verify", FROM_ID, 1, verifyBody(CURRENT_CODE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.alreadyVerified").value(true))
                .andExpect(jsonPath("$.data.finishTime").value(org.hamcrest.Matchers.containsString("2026-12-02")));

        verify(items, never()).finishItemsByOrder(anyLong());
        verify(creditPort, never()).onOrderCompleted(any());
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

    private void givenRow(ExchangeOrder order) {
        this.row = order;
        lenient().when(items.selectByLockRef(order.getId())).thenReturn(java.util.List.of());
    }

    private static ExchangeOrder goodsOrder(int orderStatus, int appointVersion, String verifyCode,
                                            String appointTime, LocalDateTime expiresAt) {
        return orderRow("goods", orderStatus, appointVersion, verifyCode, appointTime, expiresAt, null);
    }

    private static ExchangeOrder skillOrder(int orderStatus, int appointVersion, String verifyCode,
                                            String appointTime, LocalDateTime expiresAt, int serviceProgress) {
        return orderRow("skill", orderStatus, appointVersion, verifyCode, appointTime, expiresAt, serviceProgress);
    }

    private static ExchangeOrder orderRow(String settlement, int orderStatus, int appointVersion,
                                          String verifyCode, String appointTime, LocalDateTime expiresAt,
                                          Integer serviceProgress) {
        ExchangeOrder order = new ExchangeOrder();
        order.setId(ORDER_ID);
        order.setOrderNo("CL2026120500088");
        order.setItemId(ITEM_ID);
        order.setOfferItemId("skill".equals(settlement) ? null : OFFER_ITEM_ID);
        order.setFromUserId(FROM_ID);
        order.setToUserId(OWNER_ID);
        order.setTradeMode("skill".equals(settlement) ? "consign" : "exchange");
        order.setSettlement(settlement);
        order.setOrderStatus(orderStatus);
        order.setAppointVersion(appointVersion);
        order.setVerifyCode(verifyCode);
        order.setAppointTime(appointTime == null ? null : parse(appointTime));
        order.setAppointPlace(appointTime == null ? null : PLACE);
        order.setVerifyExpiresAt(expiresAt);
        order.setServiceProgress(serviceProgress);
        order.setServiceProviderId("skill".equals(settlement) ? OWNER_ID : null);
        order.setCreateTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));
        return order;
    }

    private static LocalDateTime parse(String text) {
        return LocalDateTime.parse(text, DateUtil.DATETIME_FMT);
    }

    /** 明天 18:00 这类永远合法的「09:00～21:00 整点/半点且晚于当前」时间 */
    private static String tomorrowAt(int hour, int minute) {
        return LocalDateTime.now(DateUtil.ZONE_SHANGHAI).plusDays(1)
                .withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                .format(DateUtil.DATETIME_FMT);
    }

    private static MockHttpSession session(long userId, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    private static MockHttpServletRequestBuilder write(String path, long userId, int authStatus, String body) {
        return post(path)
                .session(session(userId, authStatus))
                .header(Const.CSRF_HEADER, CSRF)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String appointBody(String appointTime, String appointPlace, int expectedVersion) {
        return """
                {"orderId":88,"appointTime":"%s","appointPlace":"%s","expectedVersion":%d}
                """.formatted(appointTime, appointPlace, expectedVersion);
    }

    private static String verifyBody(String verifyCode) {
        return """
                {"verifyCode":"%s"}
                """.formatted(verifyCode);
    }
}
