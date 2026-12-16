package com.csu.loop.task;

import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.service.NotifySender;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPortGateway;
import com.csu.loop.util.AppointRule;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.OrderStateMachine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * 超时未面交自动关单任务（B29～B31 的兜底闭环）。
 *
 * <p>规则（冻结口径见 {@code docs/04-实现/04-10_..._接口与实现契约_本阶段.md} 第四章）：
 * 每 10 分钟扫描「{@code order_status = 2 待面交} 且 {@code appoint_time + 24h < now}」的在途单，
 * 逐单以<b>幂等条件 {@code WHERE order_status = 2}</b> 更新为 {@code 5 已违约}
 * （{@code close_reason = 超时未面交，系统自动关闭}），随后按持锁归属释放本单锁定的物品，
 * 最后投递信用事件。</p>
 *
 * <p><b>关于扣分：</b>概要设计第三章（五）3 要求「超时核查须区别未能交接和已认定的爽约责任，
 * 避免无证扣双方分」，而 {@code exchange_order} 没有任何可判定责任方的字段，
 * 故本任务投递的事件 {@code breachingUserId} 恒为 {@code null}：信用模块只记录、不扣分。
 * 需要真正扣分时应由举报/申诉或双方确认链路另行认定责任方，不在本任务职责内。</p>
 *
 * <p><b>关于扫描范围：</b>{@code exchange_order} 只有 {@code idx_item_status(item_id, order_status)}，
 * 本任务按 {@code order_status + appoint_time} 过滤无法命中索引，且 schema 已冻结不得加索引，
 * 因此用 {@code LIMIT} 限制单轮处理量 + 10 分钟节流控制压力；也只处理「已预约」的单，
 * 「从未预约的待确认/已确认单」的超时规则概要设计未定义，本阶段不做。</p>
 */
@Component
public class CloseOrderTask {

    private static final Logger log = LoggerFactory.getLogger(CloseOrderTask.class);

    /** 单轮最多处理的超时单数（无索引可用的限流手段）。 */
    public static final int BATCH_LIMIT = 200;

    private final ExchangeOrderMapper orders;
    private final ItemMapper items;
    private final CreditPortGateway credit;
    private final NotifySender notifySender;

    public CloseOrderTask(ExchangeOrderMapper orders, ItemMapper items, CreditPortGateway credit,
                          NotifySender notifySender) {
        this.orders = orders;
        this.items = items;
        this.credit = credit;
        this.notifySender = notifySender;
    }

    /** 每 10 分钟执行一次；主类 {@code LoopApplication} 已开启 {@code @EnableScheduling}。 */
    @Scheduled(cron = "0 0/10 * * * ?")
    public void closeOverdueOrders() {
        CloseSummary summary = runOnce();
        if (summary.scanned() > 0) {
            log.info("超时关单任务结束: scanned={}, closed={}, skipped={}",
                    summary.scanned(), summary.closed(), summary.skipped());
        }
    }

    /**
     * 单轮执行（供定时回调与测试直接调用），返回本轮汇总；单条失败不影响整批。
     */
    public CloseSummary runOnce() {
        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        LocalDateTime deadline = AppointRule.overdueBefore(now);

        List<ExchangeOrder> overdue;
        try {
            overdue = orders.selectOverduePendingMeetOrders(
                    deadline, OrderStateMachine.PENDING_MEET, BATCH_LIMIT);
        } catch (RuntimeException ex) {
            log.error("超时关单扫描失败，本轮跳过: err={}", ex.toString());
            return new CloseSummary(0, 0, 0);
        }
        if (overdue == null || overdue.isEmpty()) {
            return new CloseSummary(0, 0, 0);
        }

        int closed = 0;
        int skipped = 0;
        for (ExchangeOrder order : overdue) {
            if (order == null || order.getId() == null) {
                skipped++;
                continue;
            }
            try {
                if (closeOne(order, deadline, now)) {
                    closed++;
                } else {
                    skipped++;
                }
            } catch (RuntimeException ex) {
                skipped++;
                log.warn("超时关单单条失败，已跳过该单: orderId={}, err={}", order.getId(), ex.toString());
            }
        }
        return new CloseSummary(overdue.size(), closed, skipped);
    }

    /**
     * 关闭单个超时单：条件更新命中才解锁与投递信用事件，保证并发/重复执行下的幂等。
     *
     * @return true 表示本次真正关闭了一单
     */
    private boolean closeOne(ExchangeOrder order, LocalDateTime deadline, LocalDateTime now) {
        // 二次确认：扫描与更新之间订单可能已被取消/核销，避免无谓的条件更新
        if (!Integer.valueOf(OrderStateMachine.PENDING_MEET).equals(order.getOrderStatus())) {
            return false;
        }
        if (order.getAppointTime() == null || !order.getAppointTime().isBefore(deadline)) {
            return false;
        }
        // 幂等条件：WHERE order_status = 2（被抢先取消/核销/他轮已处理时影响行数为 0）
        if (orders.updateStatusConditionally(order.getId(), OrderStateMachine.PENDING_MEET,
                OrderStateMachine.BREACHED, AppointRule.TIMEOUT_CLOSE_REASON, null) != 1) {
            return false;
        }
        releaseLockedItems(order);
        // 站内通知：超时关单属于关键节点，双方都要收到（异步投递，异常不影响已关闭的单）
        try {
            notifyClosed(order);
        } catch (RuntimeException ex) {
            log.warn("超时关单站内通知异常，已忽略（订单已关闭）: orderId={}, err={}", order.getId(), ex.toString());
        }
        // 信用分违约钩子：不指定违约方（无归属证据），实现方不得据此扣分。
        // 钩子单独兜底：信用模块异常绝不能把一单「已经关成功」的单记成 skipped。
        try {
            credit.onOrderBreached(CreditEvent.breachedByTimeout(
                    order.getId(), order.getFromUserId(), order.getToUserId(),
                    AppointRule.TIMEOUT_CLOSE_REASON, now));
        } catch (RuntimeException ex) {
            log.warn("信用分违约钩子异常，已忽略（订单已关闭）: orderId={}, err={}", order.getId(), ex.toString());
        }
        return true;
    }

    /**
     * 按持锁归属释放本单锁定的每一件物品（口径与一期 OrderServiceImpl#releaseLockedItems 一致）：
     * goods/cash 为 itemId + offerItemId，skill 单不占用换取物；释放条件由 SQL 内的
     * {@code lock_kind='order' AND lock_ref_id=#{orderId}} 兜底，禁止无归属解锁。
     */
    private void releaseLockedItems(ExchangeOrder order) {
        for (Long itemId : lockTargets(order)) {
            items.unlockItemByOrder(itemId, order.getId());
        }
    }

    /** 本单应释放的物品 ID 升序集合（与锁定时的升序口径一致，避免死锁）。 */
    private static List<Long> lockTargets(ExchangeOrder order) {
        TreeSet<Long> targets = new TreeSet<>();
        if (order.getItemId() != null) {
            targets.add(order.getItemId());
        }
        if (!"skill".equals(order.getSettlement()) && order.getOfferItemId() != null) {
            targets.add(order.getOfferItemId());
        }
        return new ArrayList<>(targets);
    }

    /**
     * 超时关单通知：给两位参与人各投递一条（去重后的用户 ID 升序，便于断言与日志稳定）。
     */
    private void notifyClosed(ExchangeOrder order) {
        for (Long userId : parties(order)) {
            notifySender.sendAfterCommit(NotifyTemplates.orderBreached(userId, order.getId(),
                    order.getOrderNo(), AppointRule.TIMEOUT_CLOSE_REASON));
        }
    }

    /** 本单两位参与人去重升序（from/to 相同或缺失时也不会重复通知）。 */
    private static List<Long> parties(ExchangeOrder order) {
        TreeSet<Long> ids = new TreeSet<>();
        if (order.getFromUserId() != null) {
            ids.add(order.getFromUserId());
        }
        if (order.getToUserId() != null) {
            ids.add(order.getToUserId());
        }
        return new ArrayList<>(ids);
    }

    /**
     * 本轮关单汇总。
     *
     * @param scanned 扫描到的超时候选单数
     * @param closed  真正关闭的单数（条件更新命中）
     * @param skipped 跳过数（已被取消/核销/他轮处理，或单条异常）
     */
    public record CloseSummary(int scanned, int closed, int skipped) {
    }
}
