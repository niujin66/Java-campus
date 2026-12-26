package com.csu.loop.service;

import com.csu.loop.dto.CreditModerationRequests.Appeal;
import com.csu.loop.dto.CreditModerationRequests.Review;
import com.csu.loop.entity.CreditLog;
import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CreditModerationMapper;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ReportMapper;
import com.csu.loop.mapper.ReviewMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CreditArchiveServiceTest {
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-26T04:00:00Z"), CreditArchiveService.SHANGHAI);
    private final CreditModerationMapper data = mock(CreditModerationMapper.class);
    private final ExchangeOrderMapper orders = mock(ExchangeOrderMapper.class);
    private final ReportMapper reports = mock(ReportMapper.class);
    private final ReviewMapper reviews = mock(ReviewMapper.class);
    private final CreditService credit = mock(CreditService.class);
    private final CreditArchiveService archive = new CreditArchiveService(data, reports, orders, reviews, credit, clock);
    private final ExchangeOrder order = new ExchangeOrder();

    @BeforeEach
    void completedSevenDaysAgo() {
        order.setId(17L);
        order.setFromUserId(5L);
        order.setToUserId(6L);
        order.setOrderStatus(3);
        order.setFinishTime(LocalDateTime.now(clock).minusDays(7));
        when(orders.selectById(17L)).thenReturn(order);
        // MyBatis 未命中返回 null，Mockito 对 Long 的默认值为 0。
        when(data.submittedReview(17L, 5L)).thenReturn(null);
        when(data.submittedReview(17L, 6L)).thenReturn(null);
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4, 5})
    void deadlineIsInclusiveAndOnlyGoodReviewsRewardTheOtherStudent(int score) {
        assertThat(archive.eligibility(5L, 17L).canReview()).isTrue();
        archive.review(5L, new Review(17L, score, "按时交接", List.of()));
        verify(reviews).insert(any());
        if (score >= 4) verify(credit).change(6L, "good_review", 17L, "review:17:5");
        else verifyNoInteractions(credit);
    }

    @Test
    void immediatelyAfterDeadlineBothReadAndWriteDenyReview() {
        assertThat(archive.eligibility(6L, 17L).canReview()).isTrue();
        order.setFinishTime(order.getFinishTime().minusNanos(1));
        assertThat(archive.eligibility(6L, 17L).canReview()).isFalse();
        assertThatExceptionOfType(BizException.class)
                .isThrownBy(() -> archive.review(6L, new Review(17L, 5, null, null)))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REVIEW_EXPIRED));
        verifyNoInteractions(reviews, credit);
    }

    @Test
    void duplicateReviewCannotTriggerAnotherReward() {
        when(reviews.insert(any())).thenThrow(new DuplicateKeyException("uk_order_from"));
        assertThatExceptionOfType(BizException.class)
                .isThrownBy(() -> archive.review(6L, new Review(17L, 5, null, null)))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_REVIEW));
        verifyNoInteractions(credit);
    }

    @Test
    void onlyTheOwnerCanAppealAndOnlyOnce() {
        CreditLog deduction = new CreditLog();
        deduction.setId(23L);
        deduction.setUserId(6L);
        deduction.setChangeValue(-15);
        when(data.lockCredit(23L)).thenReturn(deduction);
        when(data.hasAppeal(23L)).thenReturn(true);
        Appeal input = new Appeal(23L, "已按约完成交接");
        assertThatExceptionOfType(BizException.class).isThrownBy(() -> archive.appeal(5L, input))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatExceptionOfType(BizException.class).isThrownBy(() -> archive.appeal(6L, input))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.STATUS_NOT_ALLOWED));
        verifyNoInteractions(reports, credit);
    }
}
