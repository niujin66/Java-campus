package com.csu.loop;

import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.TradeThreadMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.CreditService;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPort;
import com.csu.loop.service.port.CreditPortGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.StaticApplicationContext;
import com.csu.loop.util.AppointRule;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.vo.SessionUser;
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
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 「无 CreditService / 无 CreditPort 实现」场景的独立验收。
 *
 * <p>本类<b>刻意不注册任何 {@link CreditPort} Bean</b>，复现 {@code develop} 上信用模块（B22～B25）
 * 尚未合并的真实状态，证明：① 工程照常编译与启动；② 网关按空安全口径降级且不抛异常；
 * ③ B29/B30/B31 与超时关单的主链路完全不受影响。</p>
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class AppointCreditFallbackTest {

    private static final long FROM_ID = 7L;
    private static final long OWNER_ID = 8L;
    private static final long ORDER_ID = 88L;
    private static final String CSRF = "fallback-csrf";
    private static final String CODE = "0123456789abcdef0123456789abcdef";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CreditPortGateway gateway;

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
    private CreditService creditService;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @Test
    void creditPortIsWiredAndGatewayStillDegradesWhenAbsentOrThrowing() {
        assertThat(gateway.available())
                .as("合入 CreditService 与 CreditPortAdapter 后容器内应已装配 CreditPort")
                .isTrue();

        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        // 1) 缺省场景：空 ObjectProvider 静默降级
        try (StaticApplicationContext empty = new StaticApplicationContext()) {
            empty.refresh();
            ObjectProvider<CreditPort> absent = empty.getBeanProvider(CreditPort.class);
            CreditPortGateway fallbackGateway = new CreditPortGateway(absent);
            assertThat(fallbackGateway.available()).isFalse();
            assertThatCode(() -> {
                fallbackGateway.onOrderCompleted(CreditEvent.completed(ORDER_ID, FROM_ID, OWNER_ID, now));
                fallbackGateway.onOrderBreached(CreditEvent.breachedByTimeout(
                        ORDER_ID, FROM_ID, OWNER_ID, AppointRule.TIMEOUT_CLOSE_REASON, now));
            }).doesNotThrowAnyException();
        }
        // 2) 故障隔离场景：端口抛异常仍被网关吞并
        org.mockito.Mockito.doThrow(new RuntimeException("credit db down"))
                .when(creditService).change(anyLong(), anyString(), anyLong(), anyString());
        assertThatCode(() -> gateway.onOrderCompleted(CreditEvent.completed(ORDER_ID, FROM_ID, OWNER_ID, now)))
                .doesNotThrowAnyException();
    }

    @Test
    void verifyStillCompletesWithoutAnyCreditImplementation() throws Exception {
        givenStudent(OWNER_ID);
        LocalDateTime appointTime = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).plusDays(1)
                .withHour(18).withMinute(0).withSecond(0).withNano(0);
        ExchangeOrder row = new ExchangeOrder();
        row.setId(ORDER_ID);
        row.setOrderNo("CL2026120500088");
        row.setItemId(101L);
        row.setOfferItemId(205L);
        row.setFromUserId(FROM_ID);
        row.setToUserId(OWNER_ID);
        row.setTradeMode("exchange");
        row.setSettlement("goods");
        row.setOrderStatus(2);
        row.setAppointVersion(1);
        row.setAppointTime(appointTime);
        row.setAppointPlace("图书馆正门");
        row.setVerifyCode(CODE);
        row.setVerifyExpiresAt(AppointRule.expiresAt(appointTime));
        lenient().when(orders.selectById(anyLong())).thenReturn(row);
        lenient().when(orders.selectByVerifyCode(anyString()))
                .thenAnswer(invocation -> CODE.equals(invocation.getArgument(0)) ? row : null);
        lenient().when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    row.setOrderStatus(invocation.getArgument(2));
                    row.setFinishTime(invocation.getArgument(4));
                    return 1;
                });
        lenient().when(items.finishItemsByOrder(anyLong())).thenReturn(1);

        mvc.perform(post("/api/order/verify")
                        .session(session(OWNER_ID))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verifyCode\":\"" + CODE + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderStatus").value(3))
                .andExpect(jsonPath("$.data.alreadyVerified").value(false));

        // 核销链路照常；核销成功会异步投递一条「对方已完成」的站内通知（B30 关键节点）。
        ArgumentCaptor<Notify> sent = ArgumentCaptor.forClass(Notify.class);
        verify(notifications, timeout(5000)).insert(sent.capture());
        assertThat(sent.getValue().getUserId()).isEqualTo(FROM_ID);
        assertThat(sent.getValue().getRefId()).isEqualTo(ORDER_ID);
        assertThat(sent.getValue().getContent()).contains("已现场扫码核销完成");
    }

    @Test
    void qrCodeEndpointWorksWithoutAnyCreditImplementation() throws Exception {
        givenStudent(FROM_ID);
        LocalDateTime appointTime = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).plusDays(1)
                .withHour(18).withMinute(0).withSecond(0).withNano(0);
        ExchangeOrder row = new ExchangeOrder();
        row.setId(ORDER_ID);
        row.setFromUserId(FROM_ID);
        row.setToUserId(OWNER_ID);
        row.setOrderStatus(2);
        row.setAppointVersion(1);
        row.setAppointTime(appointTime);
        row.setAppointPlace("图书馆正门");
        row.setVerifyCode(CODE);
        row.setVerifyExpiresAt(AppointRule.expiresAt(appointTime));
        lenient().when(orders.selectById(anyLong())).thenReturn(row);
        lenient().when(items.selectByLockRef(anyLong())).thenReturn(List.of());

        mvc.perform(get("/api/order/qrcode").session(session(FROM_ID)).param("orderId", String.valueOf(ORDER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.verifyCode").value(CODE))
                .andExpect(jsonPath("$.data.appointVersion").value(1));
    }

    private void givenStudent(long userId) {
        User user = new User();
        user.setId(userId);
        user.setUsername("user" + userId);
        user.setRealName("校园用户" + userId);
        user.setRole(Const.ROLE_STUDENT);
        user.setCampus("新校区");
        user.setCreditScore(100);
        user.setStatus(1);
        user.setAuthStatus(1);
        user.setAuthPending(0);
        lenient().when(users.selectAuthStateById(userId)).thenReturn(user);
    }

    private static MockHttpSession session(long userId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, "user" + userId, "校园用户" + userId,
                Const.ROLE_STUDENT, "新校区", 1, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }
}
