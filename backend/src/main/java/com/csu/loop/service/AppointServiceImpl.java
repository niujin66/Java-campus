package com.csu.loop.service;

import com.csu.loop.dto.order.OrderAppointDTO;
import com.csu.loop.dto.order.OrderVerifyDTO;
import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPortGateway;
import com.csu.loop.util.AppointRule;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.OrderStateMachine;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.QrCodeUtil;
import com.csu.loop.util.VerifyCodeUtil;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderQrCodeVO;
import com.csu.loop.vo.OrderVerifyResultVO;
import com.csu.loop.vo.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;

/**
 * 预约面交与扫码核销业务实现（B29、B30、B31）。
 *
 * <p>实现口径真源：{@code docs/04-实现/04-10_预约面交与扫码核销模块_B29-B31_接口与实现契约_本阶段.md}
 * 第二、三章（细节决策亦冻结于该文档）。三条铁律：</p>
 * <ol>
 *   <li><b>版本即一切</b>：预约成功以 {@code updateAppointConditionally} 的
 *       {@code WHERE id=? AND order_status=? AND appoint_version=?} 单条 CAS 完成「状态 1/2 → 2 +
 *       版本 +1 + 令牌整体覆写」，因此并发改约最多一方命中（另一方 2017），
 *       且上一版本二维码立即失效（旧码核销落 2011）。</li>
 *   <li><b>核销令牌只有一个出口</b>：令牌仅由 {@link #qrCode} 回传，
 *       {@code OrderDetailVO}、操作日志、审计日志一律不含。</li>
 *   <li><b>重复扫码不重复计分</b>：已完成单的当前码重扫走幂等回显（原 finishTime + alreadyVerified），
 *       不再变更订单、不再核销物品、不再投递信用事件。</li>
 * </ol>
 *
 * <p>信用分联动一律经 {@link CreditPortGateway}（{@code ObjectProvider} 空安全降级）：
 * 信用模块（B22～B25）尚未合并时只记日志，核销主链路照常成功。</p>
 */
@Service
public class AppointServiceImpl implements AppointService {

    private static final String SETTLEMENT_SKILL = "skill";
    private static final int SKILL_CONFIRMED = OrderStateMachine.SKILL_CONFIRMED;
    /** 核销二维码边长（像素）；与捐赠验真二维码保持同一量级。 */
    private static final int QR_IMAGE_SIZE = 260;

    private static final DateTimeFormatter MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 终态：3 已完成 / 4 已取消 / 5 已违约，任何再操作一律 2012。 */
    private static final Set<Integer> CLOSED_STATUSES = Set.of(
            OrderStateMachine.COMPLETED, OrderStateMachine.CANCELLED, OrderStateMachine.BREACHED);

    private final ExchangeOrderMapper orders;
    private final ItemMapper items;
    private final NotifySender notifySender;
    private final OrderService orderService;
    private final CreditPortGateway credit;

    public AppointServiceImpl(ExchangeOrderMapper orders, ItemMapper items, NotifySender notifySender,
                              OrderService orderService, CreditPortGateway credit) {
        this.orders = orders;
        this.items = items;
        this.notifySender = notifySender;
        this.orderService = orderService;
        this.credit = credit;
    }

    // ------------------------------------------------------------------ B29

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO appoint(OrderAppointDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        Long userId = requireUserId(actor);
        if (dto == null || dto.getOrderId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流转单编号不能为空");
        }

        ExchangeOrder order = requireOrder(dto.getOrderId());
        if (!isParticipant(order, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅本单参与双方可提交面交预约");
        }
        assertOrderNotClosed(order);
        assertSkillDeliveryConfirmed(order);

        int currentStatus = order.getOrderStatus() == null ? -1 : order.getOrderStatus();
        if (currentStatus != OrderStateMachine.CONFIRMED && currentStatus != OrderStateMachine.PENDING_MEET) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单尚未确认或已结束，不能提交面交预约");
        }
        OrderStateMachine.assertOrderTransition(currentStatus, OrderStateMachine.PENDING_MEET);

        int currentVersion = order.getAppointVersion() == null
                ? AppointRule.INITIAL_VERSION : order.getAppointVersion();
        int expectedVersion = dto.getExpectedVersion() == null
                ? AppointRule.INITIAL_VERSION : dto.getExpectedVersion();
        if (expectedVersion != currentVersion) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        LocalDateTime appointTime = parseAppointTime(dto.getAppointTime());
        if (!DateUtil.isHalfHourBetween9And21(appointTime)) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "预约面交时间须晚于当前时间，且为 09:00～21:00 之间的整点或半点");
        }
        String appointPlace = normalizePlace(dto.getAppointPlace());

        // 改约即换码：新令牌整体覆写 verify_code，上一版本二维码立即失效（旧码 2011）
        String verifyCode = VerifyCodeUtil.generate();
        LocalDateTime expiresAt = AppointRule.expiresAt(appointTime);
        int targetVersion = currentVersion + 1;

        if (orders.updateAppointConditionally(order.getId(), currentStatus, OrderStateMachine.PENDING_MEET,
                currentVersion, targetVersion, appointTime, appointPlace, verifyCode, expiresAt) != 1) {
            // CAS 未命中：并发改约／状态已被取消或核销 -> 乐观锁冲突
            throw new BizException(ErrorCode.VERSION_CONFLICT, "预约版本已变化，请刷新后按最新版本重新提交");
        }

        notifyCounterparty(order, userId, appointTime, appointPlace, targetVersion);
        // 详情装配复用一期 OrderService.detail（含 actorRole / lockedItems），避免重复实现脱敏口径
        return orderService.detail(order.getId(), actor);
    }

    // ------------------------------------------------------------------ B31

    @Override
    public OrderQrCodeVO qrCode(Long orderId, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        Long userId = requireUserId(actor);
        ExchangeOrder order = requireOrder(orderId);
        if (!isParticipant(order, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅本单参与双方可获取核销二维码");
        }
        assertOrderNotClosed(order);

        String verifyCode = trimToNull(order.getVerifyCode());
        Integer version = order.getAppointVersion();
        if (verifyCode == null || order.getAppointTime() == null
                || version == null || version <= AppointRule.INITIAL_VERSION) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "本单尚未提交面交预约，暂无可用的核销码");
        }

        OrderQrCodeVO vo = new OrderQrCodeVO();
        vo.setOrderId(order.getId());
        vo.setVerifyCode(verifyCode);
        vo.setAppointVersion(version);
        vo.setExpiresAt(order.getVerifyExpiresAt());
        vo.setAppointTime(order.getAppointTime());
        vo.setAppointPlace(order.getAppointPlace());
        vo.setQrImageUrl(QrCodeUtil.toBase64(
                VerifyCodeUtil.qrPayload(order.getId(), version, verifyCode), QR_IMAGE_SIZE));
        return vo;
    }

    // ------------------------------------------------------------------ B30

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderVerifyResultVO verify(OrderVerifyDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        Long userId = requireUserId(actor);
        String code = VerifyCodeUtil.extractCode(dto == null ? null : dto.getVerifyCode());
        if (code == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "核销码不能为空");
        }

        // 令牌全局唯一（uk_order_verify），据令牌反查本单；查不到即旧版本码 / 伪造码
        ExchangeOrder order = orders.selectByVerifyCode(code);
        if (order == null) {
            throw new BizException(ErrorCode.VERIFY_CODE_INVALID);
        }
        if (!isParticipant(order, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅本单参与双方可扫码核销");
        }

        Integer status = order.getOrderStatus();
        // 幂等优先：已完成单的当前码重扫回显原 finishTime，不做任何变更、不重复计分
        if (Integer.valueOf(OrderStateMachine.COMPLETED).equals(status)) {
            return idempotentResult(order);
        }
        if (status != null && CLOSED_STATUSES.contains(status)) {
            throw new BizException(ErrorCode.ORDER_TIMEOUT_CLOSED);
        }
        assertSkillDeliveryConfirmed(order);
        if (!Integer.valueOf(OrderStateMachine.PENDING_MEET).equals(status)) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单未进入待面交状态，不能核销");
        }

        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        if (VerifyCodeUtil.isExpired(order.getVerifyExpiresAt(), now)) {
            throw new BizException(ErrorCode.VERIFY_CODE_INVALID);
        }

        OrderStateMachine.assertOrderTransition(OrderStateMachine.PENDING_MEET, OrderStateMachine.COMPLETED);
        if (orders.updateStatusConditionally(order.getId(), OrderStateMachine.PENDING_MEET,
                OrderStateMachine.COMPLETED, null, now) != 1) {
            // 并发核销：另一方或另一终端已抢先完成 -> 同样按幂等回显，而不是抛错
            ExchangeOrder latest = orders.selectById(order.getId());
            if (latest != null && Integer.valueOf(OrderStateMachine.COMPLETED).equals(latest.getOrderStatus())) {
                return idempotentResult(latest);
            }
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单状态已变更，请刷新后重试");
        }

        items.finishItemsByOrder(order.getId());
        // 信用分加分钩子：无 CreditPort 实现时网关静默降级，不阻断核销
        credit.onOrderCompleted(CreditEvent.completed(order.getId(), order.getFromUserId(), order.getToUserId(), now));
        // 站内通知钩子：通知对方「已现场核销完成」，异步投递且异常隔离
        notifyVerified(order, userId);

        OrderVerifyResultVO vo = new OrderVerifyResultVO();
        vo.setOrderId(order.getId());
        vo.setOrderStatus(OrderStateMachine.COMPLETED);
        vo.setFinishTime(now);
        vo.setAlreadyVerified(false);
        return vo;
    }

    // ------------------------------------------------------------------ 内部实现

    private static OrderVerifyResultVO idempotentResult(ExchangeOrder order) {
        OrderVerifyResultVO vo = new OrderVerifyResultVO();
        vo.setOrderId(order.getId());
        vo.setOrderStatus(OrderStateMachine.COMPLETED);
        vo.setFinishTime(order.getFinishTime());
        vo.setAlreadyVerified(true);
        return vo;
    }

    /** 技能互助单必须先由接收方确认服务交付（service_progress=2）才能预约与核销。 */
    private static void assertSkillDeliveryConfirmed(ExchangeOrder order) {
        if (SETTLEMENT_SKILL.equals(order.getSettlement())
                && !Integer.valueOf(SKILL_CONFIRMED).equals(order.getServiceProgress())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "技能互助单需对方确认服务交付（service_progress=2）后才能预约面交与核销");
        }
    }

    private static void assertOrderNotClosed(ExchangeOrder order) {
        if (CLOSED_STATUSES.contains(order.getOrderStatus())) {
            throw new BizException(ErrorCode.ORDER_TIMEOUT_CLOSED);
        }
    }

    private ExchangeOrder requireOrder(Long orderId) {
        if (orderId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流转单编号不能为空");
        }
        ExchangeOrder order = orders.selectById(orderId);
        if (order == null) {
            // 保持"资源不存在不泄露"口径
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单不存在或不可见");
        }
        return order;
    }

    private static Long requireUserId(SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return actor.getUserId();
    }

    private static boolean isParticipant(ExchangeOrder order, Long userId) {
        return userId != null
                && (userId.equals(order.getFromUserId()) || userId.equals(order.getToUserId()));
    }

    /** 契约线格式 yyyy-MM-dd HH:mm:ss，宽容接受 ISO-8601（T 分隔）与分钟精度；其余 1001。 */
    private static LocalDateTime parseAppointTime(String raw) {
        String text = trimToNull(raw);
        if (text == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "预约面交时间不能为空");
        }
        String normalized = text.replace('T', ' ');
        for (DateTimeFormatter formatter : new DateTimeFormatter[]{DateUtil.DATETIME_FMT, MINUTE_FMT}) {
            try {
                return LocalDateTime.parse(normalized, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种格式
            }
        }
        throw new BizException(ErrorCode.PARAM_ERROR, "预约面交时间格式应为 yyyy-MM-dd HH:mm:ss");
    }

    private static String normalizePlace(String raw) {
        String place = trimToNull(raw);
        if (place == null || place.length() > AppointRule.PLACE_MAX_LENGTH) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "预约面交地点不能为空且不超过 " + AppointRule.PLACE_MAX_LENGTH + " 字");
        }
        return place;
    }

    /**
     * 预约/改约成功后的站内通知：通知**对方**当前版本与时间地点。
     *
     * <p>投递走 {@link NotifySender#sendAfterCommit}（主事务提交后异步落库），
     * 通知失败或异步异常都不会回滚已经 CAS 落库的预约。</p>
     */
    private void notifyCounterparty(ExchangeOrder order, Long actorUserId,
                                    LocalDateTime appointTime, String appointPlace, int version) {
        Long target = actorUserId.equals(order.getFromUserId()) ? order.getToUserId() : order.getFromUserId();
        if (target == null || target.equals(actorUserId)) {
            return;
        }
        notifySender.sendAfterCommit(NotifyTemplates.appointUpdated(target, actorUserId, order.getId(),
                order.getOrderNo(), DateUtil.format(appointTime), appointPlace, version));
    }

    /**
     * 核销成功后的站内通知（B30）：通知**对方**本单已现场完成。
     */
    private void notifyVerified(ExchangeOrder order, Long actorUserId) {
        Long target = actorUserId.equals(order.getFromUserId()) ? order.getToUserId() : order.getFromUserId();
        if (target == null || target.equals(actorUserId)) {
            return;
        }
        notifySender.sendAfterCommit(NotifyTemplates.orderVerified(target, actorUserId, order.getId(), order.getOrderNo()));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
