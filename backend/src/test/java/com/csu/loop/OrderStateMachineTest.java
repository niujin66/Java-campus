package com.csu.loop;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.util.OrderStateMachine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderStateMachineTest {

    @Test
    void validOrderTransitionsShouldPass() {
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(0, 1));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(1, 2));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(2, 3));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(0, 4));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(1, 4));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(2, 4));
        assertDoesNotThrow(() -> OrderStateMachine.assertOrderTransition(2, 5));
    }

    @Test
    void invalidOrderTransitionsShouldThrow2005() {
        BizException ex1 = assertThrows(BizException.class, () -> OrderStateMachine.assertOrderTransition(0, 3));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex1.getErrorCode());

        BizException ex2 = assertThrows(BizException.class, () -> OrderStateMachine.assertOrderTransition(3, 4));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex2.getErrorCode());

        BizException ex3 = assertThrows(BizException.class, () -> OrderStateMachine.assertOrderTransition(4, 1));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex3.getErrorCode());
    }

    @Test
    void skillProgressTransitionsShouldFollow0To1To2() {
        assertEquals(1, OrderStateMachine.nextSkillProgress(0, "submit"));
        assertEquals(2, OrderStateMachine.nextSkillProgress(1, "confirm"));
        assertThrows(BizException.class, () -> OrderStateMachine.nextSkillProgress(0, "confirm"));
        assertThrows(BizException.class, () -> OrderStateMachine.nextSkillProgress(2, "submit"));
    }
}
