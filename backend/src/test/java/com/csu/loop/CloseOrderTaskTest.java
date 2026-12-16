package com.csu.loop;

import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Notify;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.service.NotifySender;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPortGateway;
import com.csu.loop.task.CloseOrderTask;
import com.csu.loop.util.AppointRule;
import com.csu.loop.util.DateUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link CloseOrderTask} 超时关单单元测试（纯 Mockito，不起 Spring 容器、不连库）。
 *
 * <p>断言的四条硬口径：① 只有 {@code order_status=2 且 appoint_time + 24h < now} 才关；
 * ② 关单必须带幂等条件（CAS 的 expectedStatus=2，影响行数 0 即跳过）；
 * ③ 关闭成功后按持锁归属释放本单物品（技能单不释放换取物）；
 * ④ 信用事件恰好投递一次且 <b>不指定违约方</b>（概要设计：避免无证扣双方分）。</p>
 */
class CloseOrderTaskTest {

    private static final long ORDER_ID = 88L;
    private static final long ITEM_ID = 101L;
    private static final long OFFER_ITEM_ID = 205L;
    private static final long FROM_ID = 7L;
    private static final long TO_ID = 8L;

    private ExchangeOrderMapper orders;
    private ItemMapper items;
    private CreditPortGateway credit;
    private NotifySender notifySender;
    private CloseOrderTask task;

    @BeforeEach
    void setUp() {
        orders = mock(ExchangeOrderMapper.class);
        items = mock(ItemMapper.class);
        // 网关本身在 AppointCreditFallbackTest 里用真实 Spring 上下文验证「无 Bean 时降级」，
        // 这里只关心本任务是否按约定调用钩子，故直接 mock 网关。
        credit = mock(CreditPortGateway.class);
        // 站内通知在 NotifySender 内自成一体（异步 + 异常隔离），本任务只需断言「有没有按约定投递」
        notifySender = mock(NotifySender.class);
        task = new CloseOrderTask(orders, items, credit, notifySender);
    }

    @Test
    void overduePendingMeetOrderIsClosedToBreachedAndBothItemsAreUnlocked() {
        ExchangeOrder order = order(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, "goods", 2, hoursAgo(25));
        givenScan(order);
        when(orders.updateStatusConditionally(eq(ORDER_ID), eq(2), eq(5),
                eq(AppointRule.TIMEOUT_CLOSE_REASON), any())).thenReturn(1);

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(summary.skipped()).isZero();

        // 幂等条件：expectedStatus 必须是 2；目标 5 已违约并写入关闭原因
        verify(orders).updateStatusConditionally(eq(ORDER_ID), eq(2), eq(5),
                eq(AppointRule.TIMEOUT_CLOSE_REASON), any());

        // 释放两件物品，且按 ID 升序（与锁定顺序一致，避免死锁）
        InOrder unlocking = inOrder(items);
        unlocking.verify(items).unlockItemByOrder(ITEM_ID, ORDER_ID);
        unlocking.verify(items).unlockItemByOrder(OFFER_ITEM_ID, ORDER_ID);

        // 信用事件恰好一次，且不指定违约方（无归属证据）
        ArgumentCaptor<CreditEvent> event = ArgumentCaptor.forClass(CreditEvent.class);
        verify(credit).onOrderBreached(event.capture());
        assertThat(event.getValue().orderId()).isEqualTo(ORDER_ID);
        assertThat(event.getValue().fromUserId()).isEqualTo(FROM_ID);
        assertThat(event.getValue().toUserId()).isEqualTo(TO_ID);
        assertThat(event.getValue().breachingUserId()).as("无归属证据时不得指定违约方").isNull();
        assertThat(event.getValue().reasonType()).isEqualTo(CreditEvent.REASON_TIMEOUT);
        assertThat(event.getValue().eventKeyFor(FROM_ID)).isEqualTo("timeout:order:88:user:7");
        verify(credit, never()).onOrderCompleted(any());

        // 站内通知：双方各一条，且指向本单（超时关单是关键节点，不能让参与人毫不知情）
        ArgumentCaptor<Notify> notices = ArgumentCaptor.forClass(Notify.class);
        verify(notifySender, times(2)).sendAfterCommit(notices.capture());
        assertThat(notices.getAllValues()).extracting(Notify::getUserId)
                .containsExactlyInAnyOrder(FROM_ID, TO_ID);
        assertThat(notices.getAllValues()).allSatisfy(notice -> {
            assertThat(notice.getRefId()).isEqualTo(ORDER_ID);
            assertThat(notice.getNotifyType()).isEqualTo("order");
            assertThat(notice.getContent()).contains(AppointRule.TIMEOUT_CLOSE_REASON);
        });
    }

    @Test
    void scanDeadlineIsNowMinusTwentyFourHours() {
        givenScan();

        LocalDateTime before = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusHours(AppointRule.TIMEOUT_HOURS);
        task.runOnce();
        LocalDateTime after = LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusHours(AppointRule.TIMEOUT_HOURS);

        ArgumentCaptor<LocalDateTime> deadline = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(orders).selectOverduePendingMeetOrders(deadline.capture(), eq(2), eq(CloseOrderTask.BATCH_LIMIT));
        assertThat(deadline.getValue()).isBetween(before.minusSeconds(5), after.plusSeconds(5));
    }

    @Test
    void skillOrderNeverReleasesTheOfferItem() {
        ExchangeOrder order = order(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, "skill", 2, hoursAgo(30));
        givenScan(order);
        when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any())).thenReturn(1);

        assertThat(task.runOnce().closed()).isEqualTo(1);

        verify(items).unlockItemByOrder(ITEM_ID, ORDER_ID);
        verify(items, never()).unlockItemByOrder(OFFER_ITEM_ID, ORDER_ID);
    }

    @Test
    void nothingHappensWhenTheScanIsEmpty() {
        givenScan();

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isZero();
        assertThat(summary.closed()).isZero();
        assertThat(summary.skipped()).isZero();
        verifyNoInteractions(items, credit);
        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
    }

    @Test
    void orderAlreadyHandledByAnotherRoundIsSkippedWithoutUnlockOrCredit() {
        ExchangeOrder order = order(ORDER_ID, ITEM_ID, OFFER_ITEM_ID, "goods", 2, hoursAgo(26));
        givenScan(order);
        // 幂等条件未命中：已被用户取消 / 已被核销 / 上一轮已关
        when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any())).thenReturn(0);

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.closed()).isZero();
        assertThat(summary.skipped()).isEqualTo(1);
        verify(items, never()).unlockItemByOrder(anyLong(), anyLong());
        verify(credit, never()).onOrderBreached(any());
        verifyNoInteractions(notifySender);
    }

    @Test
    void rowsThatAreNoLongerPendingOrNoLongerOverdueAreSkippedBeforeAnyUpdate() {
        // 扫描与更新之间被取消（状态已变）
        ExchangeOrder cancelled = order(ORDER_ID, ITEM_ID, null, "goods", 4, hoursAgo(30));
        // 未超时（预约时间还在 24h 窗口内）
        ExchangeOrder fresh = order(99L, ITEM_ID, null, "goods", 2, hoursAgo(1));
        givenScan(cancelled, fresh);

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isEqualTo(2);
        assertThat(summary.closed()).isZero();
        assertThat(summary.skipped()).isEqualTo(2);
        verify(orders, never()).updateStatusConditionally(anyLong(), any(), any(), any(), any());
        verifyNoInteractions(items, credit);
    }

    @Test
    void oneFailingOrderDoesNotStopTheRestOfTheBatch() {
        ExchangeOrder first = order(ORDER_ID, ITEM_ID, null, "goods", 2, hoursAgo(30));
        ExchangeOrder second = order(99L, 201L, null, "goods", 2, hoursAgo(31));
        givenScan(first, second);
        when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any())).thenReturn(1);
        when(items.unlockItemByOrder(eq(ITEM_ID), anyLong())).thenThrow(new IllegalStateException("db down"));

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isEqualTo(2);
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(summary.skipped()).isEqualTo(1);
        // 第二单照常处理
        verify(items).unlockItemByOrder(201L, 99L);
        verify(credit).onOrderBreached(any(CreditEvent.class));
    }

    @Test
    void creditHookFailureDoesNotFlipAClosedOrderIntoASkippedOne() {
        ExchangeOrder order = order(ORDER_ID, ITEM_ID, null, "goods", 2, hoursAgo(30));
        givenScan(order);
        when(orders.updateStatusConditionally(anyLong(), any(), any(), any(), any())).thenReturn(1);
        org.mockito.Mockito.doThrow(new IllegalStateException("credit module down"))
                .when(credit).onOrderBreached(any(CreditEvent.class));

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.closed()).as("信用模块故障不得影响关单结果计数").isEqualTo(1);
        assertThat(summary.skipped()).isZero();
        verify(items).unlockItemByOrder(ITEM_ID, ORDER_ID);
    }

    @Test
    void scanFailureIsSwallowedAsAnEmptyRound() {
        when(orders.selectOverduePendingMeetOrders(any(), any(), anyInt()))
                .thenThrow(new RuntimeException("db down"));

        assertThatCode(task::closeOverdueOrders).doesNotThrowAnyException();
        assertThat(task.runOnce().scanned()).isZero();
    }

    @Test
    void rowsWithoutIdAreSkippedSafely() {
        ExchangeOrder broken = order(null, ITEM_ID, null, "goods", 2, hoursAgo(30));
        givenScan(broken, null);

        CloseOrderTask.CloseSummary summary = task.runOnce();

        assertThat(summary.scanned()).isEqualTo(2);
        assertThat(summary.closed()).isZero();
        assertThat(summary.skipped()).isEqualTo(2);
        verifyNoInteractions(items, credit);
    }

    // ------------------------------------------------------------------ helpers

    private void givenScan(ExchangeOrder... rows) {
        when(orders.selectOverduePendingMeetOrders(any(), any(), anyInt()))
                .thenReturn(rows == null ? List.of() : java.util.Arrays.asList(rows));
    }

    private static LocalDateTime hoursAgo(int hours) {
        return LocalDateTime.now(DateUtil.ZONE_SHANGHAI).minusHours(hours);
    }

    private static ExchangeOrder order(Long id, Long itemId, Long offerItemId, String settlement,
                                       int orderStatus, LocalDateTime appointTime) {
        if (id == null) {
            return null;
        }
        ExchangeOrder order = new ExchangeOrder();
        order.setId(id);
        order.setOrderNo("CL2026120500" + id);
        order.setItemId(itemId);
        order.setOfferItemId(offerItemId);
        order.setSettlement(settlement);
        order.setTradeMode("skill".equals(settlement) ? "consign" : "exchange");
        order.setFromUserId(FROM_ID);
        order.setToUserId(TO_ID);
        order.setOrderStatus(orderStatus);
        order.setAppointTime(appointTime);
        order.setAppointVersion(1);
        order.setVerifyCode("0123456789abcdef0123456789abcdef");
        order.setVerifyExpiresAt(appointTime == null ? null : AppointRule.expiresAt(appointTime));
        return order;
    }
}
