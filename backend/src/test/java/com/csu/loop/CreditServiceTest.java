package com.csu.loop;

import com.csu.loop.entity.CreditLog;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CreditLogMapper;
import com.csu.loop.mapper.CreditModerationMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.CreditService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CreditServiceTest {
    private final CreditLogMapper logs = mock(CreditLogMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final CreditModerationMapper moderation = mock(CreditModerationMapper.class);
    private final NotifyMapper notifications = mock(NotifyMapper.class);
    private final CreditService credit = new CreditService(logs, users, moderation, notifications);

    @Test
    void refundRestoresOriginalDeltaOnceAndNotifiesOnCrossingSixty() {
        CreditLog original = new CreditLog();
        original.setId(42L);
        original.setUserId(6L);
        original.setChangeValue(-10);
        when(logs.insert(any())).thenReturn(1).thenThrow(new DuplicateKeyException("uk_credit_event"));
        when(users.addCreditScore(6L, 10)).thenReturn(1);
        when(moderation.currentCredit(6L)).thenReturn(60);

        credit.refundAppeal(original);
        credit.refundAppeal(original);

        var events = ArgumentCaptor.forClass(CreditLog.class);
        verify(logs, times(2)).insert(events.capture());
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(event.getEventKey()).isEqualTo("appeal:42");
            assertThat(event.getChangeValue()).isEqualTo(10);
            assertThat(event.getRefId()).isEqualTo(42L);
        });
        verify(users).addCreditScore(6L, 10);
        verify(notifications).insert(any());
        assertThat(original.getChangeValue()).isEqualTo(-10);
    }

    @Test
    void completionCreditsBothParticipantsAndSkipsAlreadyRecordedEvents() {
        when(logs.insert(any())).thenReturn(1, 1).thenThrow(new DuplicateKeyException("uk_credit_event"));
        when(users.addCreditScore(5L, 5)).thenReturn(1);
        when(users.addCreditScore(6L, 5)).thenReturn(1);
        when(moderation.currentCredit(5L)).thenReturn(105);
        when(moderation.currentCredit(6L)).thenReturn(105);

        credit.change(5L, "finish", 10L, "skill:finish:10");
        credit.change(6L, "finish", 10L, "skill:finish:10");
        credit.change(5L, "finish", 10L, "skill:finish:10");

        ArgumentCaptor<CreditLog> events = ArgumentCaptor.forClass(CreditLog.class);
        verify(logs, times(3)).insert(events.capture());
        assertThat(events.getAllValues()).extracting(CreditLog::getUserId).containsExactly(5L, 6L, 5L);
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(event.getChangeValue()).isEqualTo(5);
            assertThat(event.getRefId()).isEqualTo(10L);
            assertThat(event.getEventKey()).isEqualTo("skill:finish:10");
        });
        verify(users).addCreditScore(5L, 5);
        verify(users).addCreditScore(6L, 5);
    }

    @Test
    void refusesAnInvalidEventBeforeAnyWrite() {
        assertThatExceptionOfType(BizException.class)
                .isThrownBy(() -> credit.change(5L, "finish", 10L, "  "))
                .satisfies(failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.PARAM_ERROR));
        verifyNoInteractions(logs, users);
    }
}
