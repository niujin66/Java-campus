package com.csu.loop.service;

import com.csu.loop.entity.Notify;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.util.NotifyTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 站内通知投递出口（B32～B34、X04 的写入侧，以及前两阶段订单/预约节点的统一通知入口）。
 *
 * <p><b>硬约束：通知绝不能回滚主订单或会话主事务。</b>本类用三重措施保证：</p>
 * <ol>
 *   <li>{@link #send(Notify)} 带 {@code @Async("asyncExecutor")}：落库发生在 {@code loop-async-*} 线程，
 *       与主事务不在同一线程、同一连接，物理上无法参与主事务提交/回滚；</li>
 *   <li>事务内调用方使用 {@link #sendAfterCommit(Notify)}：主事务 <b>提交成功后</b> 才投递，
 *       主事务回滚则通知根本不发出（不会留下指向不存在订单的孤儿通知）；</li>
 *   <li>渲染与落库的异常在 {@link #safeDeliver(Notify)} 内被完全吞掉（只记 warn 日志），
 *       连异步线程池拒绝执行也一并兜底，任何异常都不会向调用方抛出。</li>
 * </ol>
 *
 * <p>{@code ObjectProvider<NotifySender>} 自引用用于拿到 {@code @Async} 代理：{@code afterCommit}
 * 回调里如果直接写 {@code this.send(...)} 会绕过代理、退化成同步执行（Spring 自调用语义）。</p>
 */
@Component
public class NotifySender {

    private static final Logger log = LoggerFactory.getLogger(NotifySender.class);

    private final NotifyMapper notifications;
    private final ObjectProvider<NotifySender> self;

    public NotifySender(NotifyMapper notifications, ObjectProvider<NotifySender> self) {
        this.notifications = notifications;
        this.self = self;
    }

    /**
     * 异步渲染模板并写入 {@code notify} 表；异常只打日志，绝不向上抛出。
     */
    @Async("asyncExecutor")
    public void send(Notify notify) {
        safeDeliver(notify);
    }

    /**
     * 事务内推荐入口：主事务提交后才异步投递；无事务上下文时等价于 {@link #send(Notify)}。
     *
     * <p>本方法自身是同步的（只注册回调，代价可忽略），因此可以在 {@code @Transactional} 方法内安全调用。</p>
     */
    public void sendAfterCommit(Notify notify) {
        if (notify == null || notify.getUserId() == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(notify);
                }
            });
            return;
        }
        dispatch(notify);
    }

    /**
     * 同步投递核心（供单测与无事务调用方直接使用）：渲染兜底 + 落库，异常一律吞掉。
     *
     * @return true 表示通知确实写入了 notify 表
     */
    public boolean safeDeliver(Notify notify) {
        try {
            if (notify == null || notify.getUserId() == null) {
                return false;
            }
            NotifyTemplates.normalize(notify);
            return notifications.insert(notify) == 1;
        } catch (Exception ex) {
            log.warn("站内通知投递失败，已忽略（不影响主业务）: userId={}, title={}, err={}",
                    notify.getUserId(), notify.getTitle(), ex.toString());
            return false;
        }
    }

    /** 提交后回调 / 无事务路径的实际派发；异步线程池拒绝时同样只记日志。 */
    private void dispatch(Notify notify) {
        try {
            self.getObject().send(notify);
        } catch (Exception ex) {
            log.warn("站内通知异步派发失败，已忽略（不影响主业务）: userId={}, err={}",
                    notify.getUserId(), ex.toString());
            safeDeliver(notify);
        }
    }
}
