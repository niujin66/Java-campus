package com.csu.loop;

import com.csu.loop.service.CreditService;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPortAdapter;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link CreditPortAdapter} 契约单元测试：
 * 1. 核销完成事件为买卖双方各记一次分，且各自携带独立的 eventKeyFor；
 * 2. 超时关单未指定违约方时严禁扣分。
 */
class CreditPortAdapterTest {

    private final CreditService creditService = mock(CreditService.class);
    private final CreditPortAdapter adapter = new CreditPortAdapter(creditService);

    @Test
    void onOrderCompletedCreditsBothDistinctParticipantsWithEventKeys() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 26, 14, 0, 0);
        CreditEvent event = CreditEvent.completed(100L, 5L, 6L, now);

        adapter.onOrderCompleted(event);

        verify(creditService).change(5L, "finish", 100L, "finish:order:100:user:5");
        verify(creditService).change(6L, "finish", 100L, "finish:order:100:user:6");
    }

    @Test
    void onOrderCompletedDeduplicatesSameUserId() {
        CreditEvent event = CreditEvent.completed(101L, 5L, 5L, LocalDateTime.of(2026, 12, 26, 14, 5, 0));

        adapter.onOrderCompleted(event);

        verify(creditService).change(5L, "finish", 101L, "finish:order:101:user:5");
    }

    @Test
    void onOrderBreachedWithoutBreachingUserNeverDeducts() {
        CreditEvent event = CreditEvent.breachedByTimeout(
                102L, 5L, 6L, "预约超时关闭", LocalDateTime.of(2026, 12, 26, 14, 10, 0));

        adapter.onOrderBreached(event);

        verifyNoInteractions(creditService);
    }

    @Test
    void onOrderBreachedWithExplicitUserDeductsOnlyThatUser() {
        CreditEvent event = new CreditEvent(
                103L, 5L, 6L, 5L, CreditEvent.REASON_TIMEOUT, "认定爽约",
                LocalDateTime.of(2026, 12, 26, 14, 15, 0));

        adapter.onOrderBreached(event);

        verify(creditService).change(5L, "timeout", 103L, "timeout:order:103:user:5");
    }
}
