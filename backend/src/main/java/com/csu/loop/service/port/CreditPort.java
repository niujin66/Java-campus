package com.csu.loop.service.port;

/**
 * 信用分联动解耦端口（Port）。
 *
 * <p><b>为什么不是 {@code ObjectProvider<CreditService>}：</b>{@code CreditService}（B22～B25）尚未合并到
 * {@code develop}，仓库里不存在该类型，直接引用会导致本模块编译失败。因此由本模块定义这个端口，
 * 信用模块合并后让其 {@code CreditService} 实现该接口（或加一层薄适配器 Bean）即可自动生效，
 * 本模块<b>零改动</b>。</p>
 *
 * <p><b>空安全降级：</b>调用方一律经 {@link CreditPortGateway} 查找端口；容器中没有实现时只记日志、
 * 绝不阻断核销与关单主链路（与 {@code SafeRedisHelper} 的降级口径一致）。
 * 端口实现抛出的任何运行时异常也会被网关吞掉并记 warn，避免信用模块故障拖垮流转链路。</p>
 *
 * <p><b>幂等：</b>实现方必须按 {@link CreditEvent#eventKeyFor(Long)} 去重；同一事件重复投递不得重复记分。</p>
 */
public interface CreditPort {

    /**
     * 流转单核销完成（B30，2 → 3）：双方各记一次履约完成意图（{@code finish}，+5）。
     */
    void onOrderCompleted(CreditEvent event);

    /**
     * 流转单因超时关闭（CloseOrderTask，2 → 5）。
     *
     * <p>事件中的 {@code breachingUserId} 在本模块恒为 {@code null}，实现方必须遵守
     * 「无归属证据不得扣分」的约定，只记录事件即可。</p>
     */
    void onOrderBreached(CreditEvent event);
}
