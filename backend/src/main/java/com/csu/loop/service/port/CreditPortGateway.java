package com.csu.loop.service.port;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 信用分端口网关：对 {@link CreditPort} 做空安全查找、日志记录与异常隔离。
 *
 * <p>关键约束：容器中<b>没有</b> {@code CreditPort} 实现（即 {@code CreditService} 尚未合并）时，
 * 核销与超时关单主链路必须照常成功——本类只记日志并返回，不抛异常。
 * 用 {@link ObjectProvider#getIfUnique()} 而非 {@code getIfAvailable()}：当出现多个实现
 * （例如信用模块同时给出 Service 与适配器）时返回 null 静默降级，而不是抛
 * {@code NoUniqueBeanDefinitionException} 打断核销。</p>
 */
@Component
public class CreditPortGateway {

    private static final Logger log = LoggerFactory.getLogger(CreditPortGateway.class);

    private final ObjectProvider<CreditPort> creditPortProvider;

    public CreditPortGateway(ObjectProvider<CreditPort> creditPortProvider) {
        this.creditPortProvider = creditPortProvider;
    }

    /** 核销完成加分钩子（B30）。无实现时静默降级。 */
    public void onOrderCompleted(CreditEvent event) {
        CreditPort port = resolve();
        if (port == null) {
            log.info("信用分端口未装配（CreditService 尚未合并），跳过完成加分事件: orderId={}, eventKey(from)={}",
                    event.orderId(), event.eventKeyFor(event.fromUserId()));
            return;
        }
        try {
            port.onOrderCompleted(event);
        } catch (RuntimeException ex) {
            log.warn("信用分完成加分钩子失败，已忽略以免阻断核销: orderId={}, err={}",
                    event.orderId(), ex.toString());
        }
    }

    /** 超时关单违约钩子：本模块不指定违约方（无归属证据），实现方不得扣分。 */
    public void onOrderBreached(CreditEvent event) {
        CreditPort port = resolve();
        if (port == null) {
            log.info("信用分端口未装配（CreditService 尚未合并），跳过违约事件（本模块未认定违约方）: orderId={}, reasonType={}",
                    event.orderId(), event.reasonType());
            return;
        }
        try {
            if (event.breachingUserId() == null) {
                log.info("超时关单未认定违约方（概要设计：避免无证扣双方分），仅投递事件: orderId={}", event.orderId());
            }
            port.onOrderBreached(event);
        } catch (RuntimeException ex) {
            log.warn("信用分违约钩子失败，已忽略以免阻断关单: orderId={}, err={}",
                    event.orderId(), ex.toString());
        }
    }

    /** 当前是否已装配信用分实现（供测试与运维自查，不参与业务判断）。 */
    public boolean available() {
        return resolve() != null;
    }

    private CreditPort resolve() {
        try {
            return creditPortProvider.getIfUnique();
        } catch (RuntimeException ex) {
            log.warn("信用分端口查找异常，按未装配降级处理: {}", ex.toString());
            return null;
        }
    }
}
