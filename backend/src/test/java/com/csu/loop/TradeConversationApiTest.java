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
import com.csu.loop.mapper.TradeMessageMapper;
import com.csu.loop.mapper.TradeThreadMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.OrderService;
import com.csu.loop.util.Const;
import com.csu.loop.vo.OrderSummaryVO;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 交易会话与结构化报价模块（X08 会话/历史、X09 发送/报价/接受/拒绝/撤回）HTTP 层集成测试。
 *
 * <p>分层口径：数据访问层全部 mock，{@code TradeConversationService} 走真实实现，
 * 因此 schema 冻结的唯一键与条件更新语义（会话复用、requestKey 去重、版本 CAS、成交单唯一）
 * 是端到端断言的。{@link OrderService} 也替换成 mock：接受报价的「成交条件整体复制、按 ID 升序锁物」
 * 已在 {@code OrderApiTest} 覆盖，这里只验证会话侧对它的调用契约与幂等分支。</p>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class TradeConversationApiTest {

    /** 会话发起方 / 当前操作人 */
    private static final long ME = 7L;
    /** 会话另一方（物品所有者） */
    private static final long PEER = 8L;
    /** 与本次会话无关的第三方 */
    private static final long OUTSIDER = 11L;
    private static final long THREAD_ID = 55L;
    private static final long ITEM_ID = 101L;
    private static final long OFFER_ITEM_ID = 205L;
    private static final long QUOTE_ID = 900L;
    private static final long MESSAGE_ID = 901L;
    private static final long ORDER_ID = 88L;
    private static final String CSRF = "conversation-csrf";
    private static final String ITEM_TITLE = "旧书一本";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private TradeThreadMapper threads;

    @MockitoBean
    private TradeMessageMapper messages;

    @MockitoBean
    private ExchangeOrderMapper orders;

    @MockitoBean
    private ItemMapper items;

    @MockitoBean
    private NotifyMapper notifications;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearPageThreadLocal() {
        PageHelper.clearPage();
    }

    // ================================================================== X08 发送

    @Test
    void firstSendCreatesTheThreadThroughTheUniqueKeyAndStoresTheTextMessage() throws Exception {
        givenStudent(ME, 1);
        givenTargetItem(PEER);
        lenient().when(threads.selectByUniqueKey(ITEM_ID, ME, PEER)).thenReturn(null);
        lenient().when(threads.insert(any(TradeThread.class))).thenAnswer(invocation -> {
            TradeThread record = invocation.getArgument(0);
            record.setId(THREAD_ID);
            return 1;
        });
        givenMessageInsertAssignsId(MESSAGE_ID);

        mvc.perform(action(firstSend(ITEM_ID, "k-send-1", "在吗？周末能面交吗")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.conversationId").value(55))
                .andExpect(jsonPath("$.data.messageId").value(901))
                .andExpect(jsonPath("$.data.version").value(0));

        // 会话唯一键：先查后插，插入时带上 uk_trade_thread 的三元组
        ArgumentCaptor<TradeThread> created = ArgumentCaptor.forClass(TradeThread.class);
        verify(threads).insert(created.capture());
        assertThat(created.getValue().getItemId()).isEqualTo(ITEM_ID);
        assertThat(created.getValue().getInitiatorId()).isEqualTo(ME);
        assertThat(created.getValue().getOwnerId()).isEqualTo(PEER);
        assertThat(created.getValue().getVersion()).isZero();

        // 消息落库：kind=text，且 requestKey 进入 uk_message_request
        ArgumentCaptor<TradeMessage> message = ArgumentCaptor.forClass(TradeMessage.class);
        verify(messages).insert(message.capture());
        assertThat(message.getValue().getThreadId()).isEqualTo((int) THREAD_ID);
        assertThat(message.getValue().getSenderId()).isEqualTo(ME);
        assertThat(message.getValue().getKind()).isEqualTo("text");
        assertThat(message.getValue().getRequestKey()).isEqualTo("k-send-1");
        assertThat(message.getValue().getContent()).isEqualTo("在吗？周末能面交吗");

        verify(threads).touchLastMessage(eq(THREAD_ID), any(LocalDateTime.class));

        // 口径：站内通知只落关键节点，聊天消息不落 notify
        verifyNoInteractions(notifications);
    }

    @Test
    void aSecondSendReusesTheExistingThreadInsteadOfCreatingANewOne() throws Exception {
        givenStudent(ME, 1);
        givenTargetItem(PEER);
        lenient().when(threads.selectByUniqueKey(ITEM_ID, ME, PEER)).thenReturn(thread(THREAD_ID, ITEM_ID, ME, PEER, 1, null, null));
        givenMessageInsertAssignsId(MESSAGE_ID);

        mvc.perform(action(firstSend(ITEM_ID, "k-send-2", "还在吗")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.conversationId").value(55))
                .andExpect(jsonPath("$.data.version").value(1));

        verify(threads, never()).insert(any(TradeThread.class));
    }

    @Test
    void aRepeatedRequestKeyReplaysTheOriginalMessageWithoutTouchingTheThread() throws Exception {
        givenStudent(ME, 1);
        TradeThread latest = thread(THREAD_ID, ITEM_ID, ME, PEER, 3, QUOTE_ID, null);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(latest);
        lenient().when(messages.selectByRequestKey(THREAD_ID, ME, "k-send-3"))
                .thenReturn(message(MESSAGE_ID, THREAD_ID, ME, "text"));

        mvc.perform(action(send(THREAD_ID, "k-send-3", "在吗？周末能面交吗")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.messageId").value(901))
                // 回放用库中最新版本回显，避免前端拿着旧版本点按钮
                .andExpect(jsonPath("$.data.version").value(3));

        verify(messages, never()).insert(any(TradeMessage.class));
        verify(threads, never()).touchLastMessage(anyLong(), any(LocalDateTime.class));
    }

    @Test
    void sendingIntoSomeoneElsesConversationIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(thread(THREAD_ID, ITEM_ID, OUTSIDER, PEER, 0, null, null));

        mvc.perform(action(send(THREAD_ID, "k-send-4", "你好")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(messages);
    }

    @Test
    void sendingIntoAMissingConversationReturns2005WithoutDisclosingExistence() throws Exception {
        givenStudent(ME, 1);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(null);

        mvc.perform(action(send(THREAD_ID, "k-send-5", "你好")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verifyNoInteractions(messages);
    }

    @Test
    void startingAConversationOnMyOwnItemIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        givenItem(ITEM_ID, ME, 1, "sell", null);

        mvc.perform(action(firstSend(ITEM_ID, "k-send-6", "自问自答")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(threads, never()).insert(any(TradeThread.class));
    }

    @Test
    void aFirstSendWithoutItemOrConversationIsRejectedWith1001() throws Exception {
        givenStudent(ME, 1);

        mvc.perform(action("{\"action\":\"send\",\"requestKey\":\"k-send-7\",\"content\":\"你好\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(threads, messages);
    }

    @Test
    void anUnsupportedActionIsRejectedBeforeTheService() throws Exception {
        givenStudent(ME, 1);

        mvc.perform(action("{\"action\":\"archive\",\"requestKey\":\"k-send-8\",\"conversationId\":55}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verifyNoInteractions(threads, messages);
    }

    // ================================================================== X09 报价

    @Test
    void quoteAdvancesTheNegotiationVersionAndStoresTheQuoteCard() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);
        givenMessageInsertAssignsId(MESSAGE_ID);
        lenient().when(threads.updateQuotePointerConditionally(eq(THREAD_ID), eq(0), eq(1), eq(MESSAGE_ID),
                any(LocalDateTime.class))).thenReturn(1);

        mvc.perform(action(quote(THREAD_ID, "k-quote-1", 0, "\"settlement\":\"cash\",\"dealPrice\":12.5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.conversationId").value(55))
                .andExpect(jsonPath("$.data.messageId").value(901))
                .andExpect(jsonPath("$.data.version").value(1));

        ArgumentCaptor<TradeMessage> card = ArgumentCaptor.forClass(TradeMessage.class);
        verify(messages).insert(card.capture());
        assertThat(card.getValue().getKind()).isEqualTo("quote");
        assertThat(card.getValue().getQuoteVersion()).isEqualTo(1);
        assertThat(card.getValue().getSettlement()).isEqualTo("cash");
        // 金额统一 setScale(2, HALF_UP)
        assertThat(card.getValue().getDealPrice()).isEqualByComparingTo(new BigDecimal("12.50"));

        // 版本推进与报价指针回填必须是同一条 CAS 更新
        verify(threads).updateQuotePointerConditionally(eq(THREAD_ID), eq(0), eq(1), eq(MESSAGE_ID),
                any(LocalDateTime.class));
    }

    @Test
    void quoteWithAStaleExpectedVersionIs2017AndWritesNothing() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);

        mvc.perform(action(quote(THREAD_ID, "k-quote-2", 0, "\"settlement\":\"cash\",\"dealPrice\":10")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        // 只查了 requestKey（未命中回放），绝不落报价消息
        verify(messages).selectByRequestKey(THREAD_ID, ME, "k-quote-2");
        verify(messages, never()).insert(any(TradeMessage.class));
        verify(threads, never()).updateQuotePointerConditionally(anyLong(), anyInt(), anyInt(), any(), any());
    }

    @Test
    void quoteOnAClosedConversationIsRejectedWith2005() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, ORDER_ID);

        mvc.perform(action(quote(THREAD_ID, "k-quote-3", 1, "\"settlement\":\"cash\",\"dealPrice\":10")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aRepeatedRequestKeyReplaysTheOriginalQuoteWithoutAdvancingTheVersionAgain() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectByRequestKey(THREAD_ID, ME, "k-quote-4"))
                .thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, ME, 1));

        mvc.perform(action(quote(THREAD_ID, "k-quote-4", 0, "\"settlement\":\"cash\",\"dealPrice\":12.5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messageId").value(900));

        verify(messages, never()).insert(any(TradeMessage.class));
        verify(threads, never()).updateQuotePointerConditionally(anyLong(), anyInt(), anyInt(), any(), any());
    }

    @Test
    void reusingARequestKeyForADifferentActionTypeIsRejectedWith1001() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        // 同一个 key 上一轮落的是文本消息：不能把它当成"报价的回放"回显
        lenient().when(messages.selectByRequestKey(THREAD_ID, ME, "k-quote-11"))
                .thenReturn(message(MESSAGE_ID, THREAD_ID, ME, "text"));

        mvc.perform(action(quote(THREAD_ID, "k-quote-11", 0, "\"settlement\":\"cash\",\"dealPrice\":12.5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aCashQuoteThatIsNotPositiveIsRejectedWith2002() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);

        mvc.perform(action(quote(THREAD_ID, "k-quote-5", 0, "\"settlement\":\"cash\",\"dealPrice\":0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2002));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aGoodsQuoteMustOfferMyOwnOnSaleItem() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);
        // 换取物属于别人
        givenItem(OFFER_ITEM_ID, PEER, 1, "sell", null);

        mvc.perform(action(quote(THREAD_ID, "k-quote-6", 0,
                "\"settlement\":\"goods\",\"offerItemId\":205")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aGoodsQuoteCannotUseAnItemThatIsNoLongerAvailable() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);
        // 本人名下但已被占用
        givenItem(OFFER_ITEM_ID, ME, 2, "sell", null);

        mvc.perform(action(quote(THREAD_ID, "k-quote-7", 0,
                "\"settlement\":\"goods\",\"offerItemId\":205")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2004));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aSkillQuoteRequiresTheServiceTerms() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);

        mvc.perform(action(quote(THREAD_ID, "k-quote-8", 0, "\"settlement\":\"skill\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void aSkillQuoteAcceptsIsoAndMinutePrecisionDeliveryDeadlines() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);
        givenMessageInsertAssignsId(MESSAGE_ID);
        lenient().when(threads.updateQuotePointerConditionally(eq(THREAD_ID), eq(0), eq(1), eq(MESSAGE_ID),
                any(LocalDateTime.class))).thenReturn(1);

        mvc.perform(action(quote(THREAD_ID, "k-quote-9", 0,
                "\"settlement\":\"skill\",\"serviceTerms\":\"上门修电脑\",\"serviceDue\":\"2026-12-20T18:00\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        ArgumentCaptor<TradeMessage> card = ArgumentCaptor.forClass(TradeMessage.class);
        verify(messages).insert(card.capture());
        assertThat(card.getValue().getServiceDue()).isEqualTo(LocalDateTime.of(2026, 12, 20, 18, 0));
        assertThat(card.getValue().getServiceTerms()).isEqualTo("上门修电脑");
    }

    @Test
    void aSkillQuoteWithAnImpossibleDateIsRejectedWith1001() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(0, null);

        // 形状合法（能过 DTO 的 @Pattern）但日历上不存在：必须由业务层兜住，不能落库
        mvc.perform(action(quote(THREAD_ID, "k-quote-10", 0,
                "\"settlement\":\"skill\",\"serviceTerms\":\"上门修电脑\",\"serviceDue\":\"2026-13-45 10:00\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    // ================================================================== X09 接受

    @Test
    void acceptTurnsTheCurrentQuoteIntoAConfirmedOrderAndNotifiesTheQuoteSender() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, PEER, 1, "sell", null));
        givenOrderServiceCreates(ORDER_ID, "CL2026120500009");
        lenient().when(threads.updateOrderConditionally(eq(THREAD_ID), eq(1), eq(2), eq(ORDER_ID),
                any(LocalDateTime.class))).thenReturn(1);

        mvc.perform(action(accept(THREAD_ID, "k-accept-1", 1, QUOTE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.conversationId").value(55))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.orderId").value(88));

        // 会话版本 + 成交单号由同一条 CAS 落定
        verify(threads).updateOrderConditionally(eq(THREAD_ID), eq(1), eq(2), eq(ORDER_ID),
                any(LocalDateTime.class));

        // 操作人只来自会话主体，不来自请求体
        ArgumentCaptor<SessionUser> actor = ArgumentCaptor.forClass(SessionUser.class);
        verify(orderService).createFromQuote(any(TradeThread.class), any(TradeMessage.class), actor.capture());
        assertThat(actor.getValue().getUserId()).isEqualTo(ME);

        // 成交通知投递给**报价发出方**（异步投递，故用 timeout 等待）
        ArgumentCaptor<Notify> sent = ArgumentCaptor.forClass(Notify.class);
        verify(notifications, timeout(5000)).insert(sent.capture());
        Notify notify = sent.getValue();
        assertThat(notify.getUserId()).isEqualTo(PEER);
        assertThat(notify.getSenderId()).isEqualTo(ME);
        assertThat(notify.getTitle()).isEqualTo("会话报价已被接受");
        assertThat(notify.getContent()).contains(ITEM_TITLE).contains("CL2026120500009");
        assertThat(notify.getRefId()).isEqualTo(ORDER_ID);
        assertThat(notify.getNotifyType()).isEqualTo("order");
        assertThat(notify.getIsRead()).isZero();
        // 下游节点不带 requestKey：uk_invite_request 只属于与本次提交一一对应的首个通知
        assertThat(notify.getRequestKey()).isNull();
    }

    @Test
    void acceptingMyOwnQuoteIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, ME, 1));

        mvc.perform(action(accept(THREAD_ID, "k-accept-2", 1, QUOTE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(orderService);
    }

    @Test
    void acceptingAQuoteFromAnotherConversationIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, 999, PEER, 1));

        mvc.perform(action(accept(THREAD_ID, "k-accept-3", 1, QUOTE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(orderService);
    }

    @Test
    void acceptingAPlainTextMessageIsRejectedWith2005() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(message(QUOTE_ID, THREAD_ID, PEER, "text"));

        mvc.perform(action(accept(THREAD_ID, "k-accept-4", 1, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verifyNoInteractions(orderService);
    }

    @Test
    void acceptingAQuoteThatIsNoLongerTheCurrentOneIs2017() throws Exception {
        givenStudent(ME, 1);
        // 会话当前有效报价已是 901，请求却拿着旧的 900
        givenOpenThread(2, null);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(thread(THREAD_ID, ITEM_ID, ME, PEER, 2, MESSAGE_ID, null));
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));

        mvc.perform(action(accept(THREAD_ID, "k-accept-5", 2, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        verifyNoInteractions(orderService);
    }

    @Test
    void acceptingAnExpiredUrgentWantedPostIs2016() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        // 加急收已过截止时间
        lenient().when(items.selectById(ITEM_ID))
                .thenReturn(item(ITEM_ID, PEER, 1, "wanted", LocalDateTime.now().minusHours(2)));

        mvc.perform(action(accept(THREAD_ID, "k-accept-6", 1, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2016));

        verifyNoInteractions(orderService);
    }

    @Test
    void acceptingAQuoteOnAnItemThatIsAlreadyTakenIs2004() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, PEER, 2, "sell", null));

        mvc.perform(action(accept(THREAD_ID, "k-accept-7", 1, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2004));

        verifyNoInteractions(orderService);
    }

    @Test
    void repeatedAcceptOfTheSameQuoteReturnsTheSameOrderIdempotently() throws Exception {
        givenStudent(ME, 1);
        // 会话已成交为 88，且 88 正好由这条报价生成
        givenOpenThread(2, ORDER_ID);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        lenient().when(orders.selectByQuoteMessageId(QUOTE_ID)).thenReturn(order(ORDER_ID));

        mvc.perform(action(accept(THREAD_ID, "k-accept-8", 2, QUOTE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(88))
                .andExpect(jsonPath("$.data.version").value(2));

        // 幂等命中：不再生成第二张单
        verify(orderService, never()).createFromQuote(any(TradeThread.class), any(TradeMessage.class), any());
        verify(threads, never()).updateOrderConditionally(anyLong(), anyInt(), anyInt(), anyLong(), any());
    }

    @Test
    void acceptingAQuoteOnAConversationClosedByAnotherOrderIs2005() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(2, ORDER_ID);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        lenient().when(orders.selectByQuoteMessageId(QUOTE_ID)).thenReturn(order(99L));

        mvc.perform(action(accept(THREAD_ID, "k-accept-9", 2, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(orderService, never()).createFromQuote(any(TradeThread.class), any(TradeMessage.class), any());
    }

    // ================================================================== X09 拒绝/撤回

    @Test
    void rejectClearsTheQuotePointerAndLeavesATextTrail() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        givenMessageInsertAssignsId(MESSAGE_ID);
        lenient().when(threads.clearQuotePointerConditionally(eq(THREAD_ID), eq(1), eq(2), any(LocalDateTime.class)))
                .thenReturn(1);

        mvc.perform(action(reject(THREAD_ID, "k-reject-1", 1, QUOTE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.messageId").value(901));

        ArgumentCaptor<TradeMessage> trail = ArgumentCaptor.forClass(TradeMessage.class);
        verify(messages).insert(trail.capture());
        assertThat(trail.getValue().getKind()).isEqualTo("text");
        assertThat(trail.getValue().getContent()).isEqualTo("已拒绝对方 V1 报价");
        assertThat(trail.getValue().getQuoteVersion()).isNull();

        // 旧报价行保留（不删不改），只把会话上的当前报价指针清空并 +1 版本
        verify(threads).clearQuotePointerConditionally(eq(THREAD_ID), eq(1), eq(2), any(LocalDateTime.class));
        verify(messages, never()).updateById(any(TradeMessage.class));
    }

    @Test
    void rejectingMyOwnQuoteIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, ME, 1));

        mvc.perform(action(reject(THREAD_ID, "k-reject-2", 1, QUOTE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void withdrawingAnActiveQuoteClearsItAndLeavesATextTrail() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        // 撤回走的是"会话上的当前报价"，不需要前端传 quoteId
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, ME, 1));
        givenMessageInsertAssignsId(MESSAGE_ID);
        lenient().when(threads.clearQuotePointerConditionally(eq(THREAD_ID), eq(1), eq(2), any(LocalDateTime.class)))
                .thenReturn(1);

        mvc.perform(action(withdraw(THREAD_ID, "k-withdraw-1", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2));

        ArgumentCaptor<TradeMessage> trail = ArgumentCaptor.forClass(TradeMessage.class);
        verify(messages).insert(trail.capture());
        assertThat(trail.getValue().getContent()).isEqualTo("已撤回本人 V1 报价");
    }

    @Test
    void withdrawingSomeoneElsesQuoteIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));

        mvc.perform(action(withdraw(THREAD_ID, "k-withdraw-2", 1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void withdrawingWithoutAnActiveQuoteIsRejectedWith2005() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, null);
        // 指针指向的报价行已经不在（例如被清理）：撤回必须报「没有可撤回的报价」而不是空指针
        lenient().when(messages.selectById(QUOTE_ID)).thenReturn(null);

        mvc.perform(action(withdraw(THREAD_ID, "k-withdraw-3", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verify(messages, never()).insert(any(TradeMessage.class));
    }

    @Test
    void rejectingOnAClosedConversationIsRejectedWith2005() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(1, ORDER_ID);

        mvc.perform(action(reject(THREAD_ID, "k-reject-3", 1, QUOTE_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));

        verifyNoInteractions(messages);
    }

    @Test
    void withdrawWithAStaleExpectedVersionIs2017() throws Exception {
        givenStudent(ME, 1);
        givenOpenThread(2, null);

        mvc.perform(action(withdraw(THREAD_ID, "k-withdraw-4", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        verifyNoInteractions(messages);
    }

    // ================================================================== X08 读取

    @Test
    void conversationListShowsOnlyMyThreadsWithThePeerAndItemSummary() throws Exception {
        givenStudent(ME, 1);
        lenient().when(threads.selectMine(ME)).thenAnswer(invocation -> pagedRows(List.of(
                thread(THREAD_ID, ITEM_ID, ME, PEER, 1, QUOTE_ID, null))));
        lenient().when(users.selectById(PEER)).thenReturn(user(PEER, "书主同学"));
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, PEER, 1, "sell", null));
        lenient().when(messages.selectLatestByThread(THREAD_ID))
                .thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));

        mvc.perform(get("/api/notify/conversations").session(session(ME, 1)).param("userId", String.valueOf(OUTSIDER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list.length()").value(1))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].conversationId").value(55))
                .andExpect(jsonPath("$.data.list[0].peerId").value(8))
                .andExpect(jsonPath("$.data.list[0].peerName").value("书主同学"))
                .andExpect(jsonPath("$.data.list[0].itemTitle").value("旧书一本"))
                .andExpect(jsonPath("$.data.list[0].latestQuoteId").value(900))
                .andExpect(jsonPath("$.data.list[0].lastMessageKind").value("quote"))
                .andExpect(jsonPath("$.data.list[0].lastMessageSenderId").value(8))
                // 诚实口径：trade_message 没有已读列，会话未读状态无法持久化，出参里不应有假字段
                .andExpect(jsonPath("$.data.list[0].unread").doesNotExist())
                .andExpect(jsonPath("$.data.list[0].unreadCount").doesNotExist());

        verify(threads).selectMine(ME);
    }

    @Test
    void lastMessagePreviewIsTruncatedForTheList() throws Exception {
        givenStudent(ME, 1);
        lenient().when(threads.selectMine(ME)).thenAnswer(invocation -> pagedRows(List.of(
                thread(THREAD_ID, ITEM_ID, ME, PEER, 0, null, null))));
        lenient().when(users.selectById(PEER)).thenReturn(user(PEER, "书主同学"));
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, PEER, 1, "sell", null));
        TradeMessage long1 = message(MESSAGE_ID, THREAD_ID, ME, "text");
        long1.setContent("啊".repeat(300));
        lenient().when(messages.selectLatestByThread(THREAD_ID)).thenReturn(long1);

        mvc.perform(get("/api/notify/conversations").session(session(ME, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].lastMessagePreview").value("啊".repeat(80)));
    }

    @Test
    void conversationDetailReturnsTheThreadPlusItsHistory() throws Exception {
        givenStudent(ME, 1);
        TradeThread mine = thread(THREAD_ID, ITEM_ID, ME, PEER, 1, QUOTE_ID, null);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(mine);
        lenient().when(users.selectById(PEER)).thenReturn(user(PEER, "书主同学"));
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, PEER, 1, "sell", null));
        lenient().when(messages.selectLatestByThread(THREAD_ID)).thenReturn(quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1));
        // 历史倒序（新 → 旧），前端渲染前需自行反转
        lenient().when(messages.selectHistory(THREAD_ID)).thenAnswer(invocation -> pagedRows(List.of(
                quoteMessage(QUOTE_ID, THREAD_ID, PEER, 1),
                message(MESSAGE_ID, THREAD_ID, ME, "text"))));

        mvc.perform(get("/api/notify/conversations").session(session(ME, 1)).param("conversationId", "55"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.conversation.conversationId").value(55))
                .andExpect(jsonPath("$.data.history.list.length()").value(2))
                .andExpect(jsonPath("$.data.history.total").value(2))
                .andExpect(jsonPath("$.data.history.list[0].messageId").value(900))
                .andExpect(jsonPath("$.data.history.list[0].kind").value("quote"))
                .andExpect(jsonPath("$.data.history.list[0].quoteVersion").value(1))
                .andExpect(jsonPath("$.data.history.list[1].kind").value("text"));
    }

    @Test
    void conversationDetailOfAThreadIAmNotInIsForbiddenWith1003() throws Exception {
        givenStudent(ME, 1);
        lenient().when(threads.selectById(THREAD_ID)).thenReturn(thread(THREAD_ID, ITEM_ID, OUTSIDER, PEER, 0, null, null));

        mvc.perform(get("/api/notify/conversations").session(session(ME, 1)).param("conversationId", "55"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(messages);
    }

    @Test
    void unverifiedStudentCannotOpenTheMessageCenter() throws Exception {
        givenStudent(ME, 0);

        mvc.perform(get("/api/notify/conversations").session(session(ME, 0)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        verifyNoInteractions(threads, messages);
    }

    // ================================================================== helpers

    /** 模拟 PageHelper 物理分页拦截器的收尾动作（mock mapper 上插件不生效，这里手工补齐） */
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

    /**
     * 会话当前状态：{@code version > 0} 即「已经有过一轮报价」，此时 {@code latest_quote_id} 指向 900
     * ——接受成交后该指针依然保留（成交只额外回填 order_id），因此两种状态都按此口径造数。
     */
    private void givenOpenThread(int version, Long orderId) {
        Long latestQuoteId = version > 0 ? QUOTE_ID : null;
        lenient().when(threads.selectById(THREAD_ID))
                .thenReturn(thread(THREAD_ID, ITEM_ID, ME, PEER, version, latestQuoteId, orderId));
    }

    private void givenTargetItem(long ownerId) {
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, ownerId, 1, "sell", null));
    }

    private void givenItem(long itemId, long ownerId, int status, String listingKind, LocalDateTime urgentUntil) {
        lenient().when(items.selectById(itemId)).thenReturn(item(itemId, ownerId, status, listingKind, urgentUntil));
    }

    private void givenMessageInsertAssignsId(long messageId) {
        lenient().when(messages.insert(any(TradeMessage.class))).thenAnswer(invocation -> {
            TradeMessage record = invocation.getArgument(0);
            if (record.getId() == null) {
                record.setId(messageId);
            }
            return 1;
        });
    }

    private void givenOrderServiceCreates(long orderId, String orderNo) {
        lenient().when(orderService.createFromQuote(any(TradeThread.class), any(TradeMessage.class), any(SessionUser.class)))
                .thenAnswer(invocation -> {
                    OrderSummaryVO summary = new OrderSummaryVO();
                    summary.setOrderId(orderId);
                    summary.setOrderNo(orderNo);
                    summary.setItemId(ITEM_ID);
                    summary.setOrderStatus(1);
                    summary.setSettlement("cash");
                    return summary;
                });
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

    private static User user(long id, String realName) {
        User user = new User();
        user.setId(id);
        user.setUsername("user" + id);
        user.setRealName(realName);
        user.setRole(Const.ROLE_STUDENT);
        return user;
    }

    private static Item item(long id, long ownerId, int status, String listingKind, LocalDateTime urgentUntil) {
        Item item = new Item();
        item.setId(id);
        item.setOwnerId(ownerId);
        item.setTitle(ITEM_TITLE);
        item.setStatus(status);
        item.setIsDeleted(0);
        item.setListingKind(listingKind);
        item.setUrgentUntil(urgentUntil);
        item.setTradeMode("exchange");
        item.setPrice(new BigDecimal("30.00"));
        return item;
    }

    private static TradeThread thread(long id, long itemId, long initiatorId, long ownerId, int version,
                                      Long latestQuoteId, Long orderId) {
        TradeThread thread = new TradeThread();
        thread.setId(id);
        thread.setItemId(itemId);
        thread.setInitiatorId(initiatorId);
        thread.setOwnerId(ownerId);
        thread.setVersion(version);
        thread.setLatestQuoteId(latestQuoteId);
        thread.setOrderId(orderId);
        thread.setLastMessageTime(LocalDateTime.of(2026, 12, 5, 10, 30));
        return thread;
    }

    private static TradeMessage message(long id, long threadId, long senderId, String kind) {
        TradeMessage message = new TradeMessage();
        message.setId(id);
        message.setThreadId((int) threadId);
        message.setSenderId(senderId);
        message.setKind(kind);
        message.setRequestKey("seed-" + id);
        message.setContent("seed message");
        message.setCreateTime(LocalDateTime.of(2026, 12, 5, 10, 31));
        return message;
    }

    private static TradeMessage quoteMessage(long id, long threadId, long senderId, int quoteVersion) {
        TradeMessage message = message(id, threadId, senderId, "quote");
        message.setQuoteVersion(quoteVersion);
        message.setSettlement("cash");
        message.setDealPrice(new BigDecimal("12.50"));
        message.setContent("报价 V" + quoteVersion);
        return message;
    }

    private static ExchangeOrder order(long id) {
        ExchangeOrder order = new ExchangeOrder();
        order.setId(id);
        order.setOrderNo("CL2026120500009");
        order.setItemId(ITEM_ID);
        order.setFromUserId(ME);
        order.setToUserId(PEER);
        order.setOrderStatus(1);
        return order;
    }

    private static MockHttpSession session(long userId, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }

    private static MockHttpServletRequestBuilder action(String body) {
        return post("/api/notify/conversation/action")
                .session(session(ME, 1))
                .header(Const.CSRF_HEADER, CSRF)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String firstSend(long itemId, String requestKey, String content) {
        return "{\"action\":\"send\",\"requestKey\":\"%s\",\"itemId\":%d,\"content\":\"%s\"}"
                .formatted(requestKey, itemId, content);
    }

    private static String send(long conversationId, String requestKey, String content) {
        return "{\"action\":\"send\",\"requestKey\":\"%s\",\"conversationId\":%d,\"content\":\"%s\"}"
                .formatted(requestKey, conversationId, content);
    }

    private static String quote(long conversationId, String requestKey, int expectedVersion, String terms) {
        return "{\"action\":\"quote\",\"requestKey\":\"%s\",\"conversationId\":%d,\"expectedVersion\":%d,%s}"
                .formatted(requestKey, conversationId, expectedVersion, terms);
    }

    private static String accept(long conversationId, String requestKey, int expectedVersion, long quoteId) {
        return "{\"action\":\"accept\",\"requestKey\":\"%s\",\"conversationId\":%d,\"expectedVersion\":%d,\"quoteId\":%d}"
                .formatted(requestKey, conversationId, expectedVersion, quoteId);
    }

    private static String reject(long conversationId, String requestKey, int expectedVersion, long quoteId) {
        return "{\"action\":\"reject\",\"requestKey\":\"%s\",\"conversationId\":%d,\"expectedVersion\":%d,\"quoteId\":%d}"
                .formatted(requestKey, conversationId, expectedVersion, quoteId);
    }

    private static String withdraw(long conversationId, String requestKey, int expectedVersion) {
        return "{\"action\":\"withdraw\",\"requestKey\":\"%s\",\"conversationId\":%d,\"expectedVersion\":%d}"
                .formatted(requestKey, conversationId, expectedVersion);
    }
}
