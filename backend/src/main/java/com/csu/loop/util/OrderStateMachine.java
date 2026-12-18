package com.csu.loop.util;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;

import java.util.Map;
import java.util.Set;

/**
 * 流转单状态机与技能交付进度校验（集中管理所有状态跃迁，越级操作统一抛 2005）
 */
public final class OrderStateMachine {

    public static final int PENDING_CONFIRM = 0;
    public static final int CONFIRMED = 1;
    public static final int PENDING_MEET = 2;
    public static final int COMPLETED = 3;
    public static final int CANCELLED = 4;
    public static final int BREACHED = 5;

    public static final int SKILL_PENDING = 0;
    public static final int SKILL_SUBMITTED = 1;
    public static final int SKILL_CONFIRMED = 2;

    private static final Map<Integer, Set<Integer>> ORDER_TRANSITIONS = Map.of(
            PENDING_CONFIRM, Set.of(CONFIRMED, CANCELLED),
            CONFIRMED, Set.of(PENDING_MEET, CANCELLED),
            PENDING_MEET, Set.of(PENDING_MEET, COMPLETED, CANCELLED, BREACHED),
            COMPLETED, Set.of(),
            CANCELLED, Set.of(),
            BREACHED, Set.of()
    );

    private OrderStateMachine() {
    }

    public static void assertOrderTransition(Integer currentStatus, int targetStatus) {
        if (currentStatus == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED);
        }
        Set<Integer> allowed = ORDER_TRANSITIONS.get(currentStatus);
        if (allowed == null || !allowed.contains(targetStatus)) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "当前流转单状态不允许变更: " + currentStatus + " -> " + targetStatus);
        }
    }

    public static int nextSkillProgress(Integer currentProgress, String action) {
        int current = currentProgress == null ? SKILL_PENDING : currentProgress;
        if ("submit".equals(action) && current == SKILL_PENDING) {
            return SKILL_SUBMITTED;
        }
        if ("confirm".equals(action) && current == SKILL_SUBMITTED) {
            return SKILL_CONFIRMED;
        }
        throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "当前技能交付状态不允许执行操作: " + action);
    }
}
