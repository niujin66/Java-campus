package com.csu.loop.service;

import com.csu.loop.entity.Item;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 物品状态机：<b>全模块唯一</b>的合法跃迁判定口。
 *
 * <p>Service 禁止直接 {@code setStatus(...)} 后 {@code updateById(...)}，
 * 一切状态变更先经本类 {@code assert*} 校验，再走带 WHERE 状态约束的守卫更新
 * （{@code ItemMapper.updateStatusGuarded} / {@code markDeletedGuarded}），
 * 从而把「先查后写」窗口内的并发状态漂移收敛成 2005。
 *
 * <p>status 语义（对齐 {@code sql/schema.sql}）：
 * 0 待审核 / 1 在售 / 2 锁定 / 3 已完成 / 4 已下架。
 *
 * <p>口径：锁定(2) 一律禁止编辑 / 下架 / 删除；已完成(3) 属终态，同样禁止
 * （已完成单不应再动物品）；已逻辑删除的行对所有写操作一律 2005。
 */
@Component
public class ItemStateMachine {

    public static final int STATUS_PENDING = 0;
    public static final int STATUS_ON_SALE = 1;
    public static final int STATUS_LOCKED = 2;
    public static final int STATUS_COMPLETED = 3;
    public static final int STATUS_OFF_SHELF = 4;

    /** 可编辑：待审、在售、已下架。 */
    private static final Set<Integer> EDITABLE = Set.of(STATUS_PENDING, STATUS_ON_SALE, STATUS_OFF_SHELF);
    /** 可下架：待审、在售、已下架（对已下架为幂等）。 */
    private static final Set<Integer> OFF_SHELVABLE = Set.of(STATUS_PENDING, STATUS_ON_SALE, STATUS_OFF_SHELF);
    /** 可逻辑删除：待审、在售、已下架。 */
    private static final Set<Integer> DELETABLE = Set.of(STATUS_PENDING, STATUS_ON_SALE, STATUS_OFF_SHELF);

    /** 物品可被公开查看的状态；待审与已下架仅本人或管理员可见。 */
    private static final Set<Integer> PUBLICLY_VISIBLE = Set.of(STATUS_ON_SALE, STATUS_LOCKED, STATUS_COMPLETED);

    public boolean canEdit(Integer status) {
        return EDITABLE.contains(status);
    }

    public boolean canOffShelf(Integer status) {
        return OFF_SHELVABLE.contains(status);
    }

    public boolean canDelete(Integer status) {
        return DELETABLE.contains(status);
    }

    /** 待审(0) 与已下架(4) 属「非公开」状态。 */
    public boolean isPubliclyVisible(Integer status) {
        return PUBLICLY_VISIBLE.contains(status);
    }

    /**
     * 下架目标状态。集中在此处产出，Service 不得字面量写 4。
     */
    public int offShelfTarget() {
        return STATUS_OFF_SHELF;
    }

    public void assertEditable(Item item) {
        assertWritable(item, "编辑");
        require(canEdit(item.getStatus()), "当前状态不允许编辑，请刷新后重试");
    }

    public void assertOffShelvable(Item item) {
        assertWritable(item, "下架");
        require(canOffShelf(item.getStatus()), "当前状态不允许下架，请刷新后重试");
    }

    public void assertDeletable(Item item) {
        assertWritable(item, "删除");
        require(canDelete(item.getStatus()), "当前状态不允许删除，请刷新后重试");
    }

    /** 存在性 + 未逻辑删除的公共前置。 */
    private void assertWritable(Item item, String action) {
        if (item == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "物品不存在或已被删除");
        }
        if (Integer.valueOf(1).equals(item.getIsDeleted())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品已删除，无法" + action);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, message);
        }
    }
}
