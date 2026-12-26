package com.csu.loop.service.port;

import com.csu.loop.service.CreditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * {@link CreditPort} 的正式适配器，将核销与违约钩子桥接到 {@link CreditService}。
 *
 * <p>幂等性由 {@link CreditEvent#eventKeyFor(Long)} 配合 {@code credit_log.uk_credit_event} 保证；
 * 超时关单无归属证据时（{@code breachingUserId == null}）严禁扣分，仅输出日志。</p>
 */
@Component
public class CreditPortAdapter implements CreditPort {

    private static final Logger log = LoggerFactory.getLogger(CreditPortAdapter.class);

    private final CreditService creditService;

    public CreditPortAdapter(CreditService creditService) {
        this.creditService = creditService;
    }

    @Override
    public void onOrderCompleted(CreditEvent event) {
        if (event == null) {
            return;
        }
        Set<Long> participants = new LinkedHashSet<>();
        if (event.fromUserId() != null) {
            participants.add(event.fromUserId());
        }
        if (event.toUserId() != null) {
            participants.add(event.toUserId());
        }
        for (Long userId : participants) {
            creditService.change(userId, event.reasonType(), event.orderId(), event.eventKeyFor(userId));
        }
    }

    @Override
    public void onOrderBreached(CreditEvent event) {
        if (event == null || event.breachingUserId() == null) {
            log.info("违约事件缺少认定责任方，按契约仅记录不扣分: orderId={}, reasonType={}",
                    event == null ? null : event.orderId(),
                    event == null ? null : event.reasonType());
            return;
        }
        Long breachingUserId = event.breachingUserId();
        creditService.change(breachingUserId, event.reasonType(), event.orderId(),
                event.eventKeyFor(breachingUserId));
    }
}
