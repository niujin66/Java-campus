package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.order.OrderCreateDTO;
import com.csu.loop.dto.order.OrderSkillCompleteDTO;
import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Notify;
import com.csu.loop.entity.TradeMessage;
import com.csu.loop.entity.TradeThread;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.service.port.CreditEvent;
import com.csu.loop.service.port.CreditPortGateway;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.IdUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.OrderStateMachine;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;

/**
 * 双模式流转业务实现（B08～B13、X10 及 X09 会话成交入口）。
 *
 * <p>实现口径真源：{@code docs/04-实现/04-09_双模式流转模块_B08-B13-X10_接口与实现契约_本阶段.md}
 * 第二、三章。所有状态跃迁先经 {@link OrderStateMachine} 校验，再以 Mapper 条件更新
 * （{@code updateStatusConditionally} / {@code updateServiceProgressConditionally}）保证并发幂等；
 * 多表写（建单+锁物、取消+解锁、完成+核销）统一 {@code @Transactional} 整体回滚。</p>
 *
 * <p>锁物顺序：按物品 ID（含 itemId 与 offerItemId）升序依次 {@code lockItemByOrder}，
 * 任一失败抛 {@link ErrorCode#ITEM_LOCKED} 让交换单不保留半边锁；释放一律走带归属条件的
 * {@code unlockItemByOrder}（{@code lock_kind='order' AND lock_ref_id=orderId}）。</p>
 */
@Service
public class OrderServiceImpl implements OrderService {

    private static final String TRADE_MODE_EXCHANGE = "exchange";
    private static final String TRADE_MODE_CONSIGN = "consign";
    private static final String SETTLEMENT_GOODS = "goods";
    private static final String SETTLEMENT_CASH = "cash";
    private static final String SETTLEMENT_SKILL = "skill";
    private static final String LISTING_KIND_WANTED = "wanted";
    private static final String ACTION_SUBMIT = "submit";
    private static final String ACTION_CONFIRM = "confirm";

    /** item.status：1 在售（可锁定） */
    private static final int ITEM_STATUS_ON_SALE = 1;
    private static final int ITEM_NOT_DELETED = 0;
    private static final int MONEY_SCALE = 2;
    private static final int INITIAL_APPOINT_VERSION = 0;
    private static final int CLOSE_REASON_MAX_LENGTH = 255;
    private static final String DEFAULT_CLOSE_REASON = "用户取消";

    private static final String ACTOR_ROLE_FROM = "from";
    private static final String ACTOR_ROLE_TO = "to";
    private static final String ACTOR_ROLE_PROVIDER = "provider";
    private static final String ACTOR_ROLE_ADMIN = "admin";

    /** 终态：3 已完成 / 4 已取消 / 5 已违约，任何再操作一律 2012 */
    private static final Set<Integer> CLOSED_STATUSES = Set.of(
            OrderStateMachine.COMPLETED, OrderStateMachine.CANCELLED, OrderStateMachine.BREACHED);

    private final ExchangeOrderMapper orders;
    private final ItemMapper items;
    /** 站内通知统一出口：异步投递 + 异常隔离，绝不影响流转单主事务 */
    private final NotifySender notifySender;
    private final CreditPortGateway credit;

    public OrderServiceImpl(ExchangeOrderMapper orders, ItemMapper items,
                            NotifySender notifySender, CreditPortGateway credit) {
        this.orders = orders;
        this.items = items;
        this.notifySender = notifySender;
        this.credit = credit;
    }

    /**
     * B08 直接发起流转单（待确认 0）。
     *
     * <p>幂等：先 {@code selectByRequestKey} 命中即原样返回；插入撞 {@code uk_direct_request}
     * 唯一键时回查原单返回（同一成功请求永远返回同一单）。隔离级别降到 READ_COMMITTED，
     * 使撞键后的回查能读到并发已提交的原单，而不是本事务早先建立的快照。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public OrderSummaryVO createDirect(OrderCreateDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        if (dto == null || dto.getItemId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "目标物品编号不能为空");
        }
        String requestKey = trimToNull(dto.getRequestKey());
        if (requestKey == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 不能为空");
        }
        Long userId = actor.getUserId();

        ExchangeOrder existing = orders.selectByRequestKey(userId, requestKey);
        if (existing != null) {
            return toSummary(existing);
        }

        String tradeMode = normalizeTradeMode(dto.getTradeMode());
        String settlement = normalizeSettlement(dto.getSettlement());
        boolean skill = SETTLEMENT_SKILL.equals(settlement);

        Item target = requireLockableItem(dto.getItemId());
        if (userId.equals(target.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能对自己发布的物品发起流转");
        }
        if (LISTING_KIND_WANTED.equals(target.getListingKind()) && target.getUrgentUntil() != null
                && target.getUrgentUntil().isBefore(LocalDateTime.now(DateUtil.ZONE_SHANGHAI))) {
            throw new BizException(ErrorCode.URGENT_EXPIRED);
        }

        // 契约第三章：exchange+goods 缺 offerItemId 或换取物非本人/非在售 → 1003 / 2004
        boolean offerRequired = SETTLEMENT_GOODS.equals(settlement) && TRADE_MODE_EXCHANGE.equals(tradeMode);
        if (offerRequired && dto.getOfferItemId() == null) {
            throw new BizException(ErrorCode.ITEM_LOCKED, "交换模式（以物换物）必须提供本人名下在售的换取物");
        }
        Long offerItemId = null;
        if (!skill && dto.getOfferItemId() != null) {
            offerItemId = requireOfferItemId(dto.getOfferItemId(), userId);
        }

        String serviceTerms = trimToNull(dto.getServiceTerms());
        if (skill && serviceTerms == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "技能单必须填写服务内容与交付约定");
        }
        BigDecimal dealPrice = normalizeMoney(dto.getDealPrice());
        if (dealPrice != null && dealPrice.signum() < 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "成交金额不能为负数");
        }

        ExchangeOrder order = new ExchangeOrder();
        order.setOrderNo(IdUtil.orderNo());
        order.setItemId(target.getId());
        order.setFromUserId(userId);
        order.setToUserId(target.getOwnerId());
        order.setTradeMode(tradeMode);
        order.setSettlement(settlement);
        // 技能单不占用请求者的换取物（lockedItems 仅 itemId）
        order.setOfferItemId(offerItemId);
        order.setDealPrice(dealPrice);
        order.setOrderStatus(OrderStateMachine.PENDING_CONFIRM);
        // 技能单交付方 = 物品所有者（to_user），发起方为交付确认方，与 actorRole 定义一致
        order.setServiceProviderId(skill ? target.getOwnerId() : null);
        order.setServiceTerms(skill ? serviceTerms : null);
        order.setServiceDue(skill ? dto.getServiceDue() : null);
        order.setServiceDelivery(skill ? trimToNull(dto.getServiceDelivery()) : null);
        order.setServiceProgress(OrderStateMachine.SKILL_PENDING);
        order.setAppointVersion(INITIAL_APPOINT_VERSION);
        order.setRequestKey(requestKey);
        order.setCreateTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));

        try {
            if (orders.insert(order) != 1) {
                throw new BizException(ErrorCode.SYSTEM_ERROR);
            }
        } catch (DuplicateKeyException ex) {
            ExchangeOrder original = orders.selectByRequestKey(userId, requestKey);
            if (original == null) {
                throw ex;
            }
            return toSummary(original);
        }

        lockItems(order);
        notifyOrderRequest(order, target, dto.getMessage());
        return toSummary(order);
    }

    /**
     * X09 会话接受最新报价后同事务生成已确认流转单（已确认 1）。
     *
     * <p>按 {@code quoteMessageId} 幂等（唯一键 {@code uk_order_quote} + 先查后插）；
     * 成交物与报价条件整体复制，随后按 ID 升序锁物并回填 {@code trade_thread.order_id}。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public OrderSummaryVO createFromQuote(TradeThread thread, TradeMessage quote, SessionUser actor) {
        Long userId = requireUserId(actor);
        if (thread == null || thread.getId() == null || thread.getItemId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "会话或成交物品信息不完整");
        }
        if (quote == null || quote.getId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "报价消息信息不完整");
        }
        if (!isParticipant(thread.getInitiatorId(), thread.getOwnerId(), userId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }

        ExchangeOrder existing = orders.selectByQuoteMessageId(quote.getId());
        if (existing != null) {
            return toSummary(existing);
        }

        Item target = requireLockableItem(thread.getItemId());
        String settlement = normalizeSettlement(quote.getSettlement());
        boolean skill = SETTLEMENT_SKILL.equals(settlement);
        Long offerItemId = skill ? null : quote.getOfferItemId();
        if (offerItemId != null) {
            // 报价换取物已由会话侧校验归属，此处仅确认可锁定
            requireLockableItem(offerItemId);
        }

        ExchangeOrder order = new ExchangeOrder();
        order.setOrderNo(IdUtil.orderNo());
        order.setItemId(target.getId());
        order.setFromUserId(thread.getInitiatorId());
        order.setToUserId(thread.getOwnerId());
        order.setTradeMode(normalizeTradeMode(target.getTradeMode()));
        order.setSettlement(settlement);
        order.setOfferItemId(offerItemId);
        order.setDealPrice(normalizeMoney(quote.getDealPrice()));
        order.setOrderStatus(OrderStateMachine.CONFIRMED);
        order.setServiceProviderId(skill ? thread.getOwnerId() : null);
        order.setServiceTerms(skill ? trimToNull(quote.getServiceTerms()) : null);
        order.setServiceDue(skill ? quote.getServiceDue() : null);
        order.setServiceDelivery(skill ? trimToNull(quote.getServiceDelivery()) : null);
        order.setServiceProgress(OrderStateMachine.SKILL_PENDING);
        order.setAppointVersion(INITIAL_APPOINT_VERSION);
        order.setQuoteMessageId(quote.getId());
        order.setCreateTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));

        try {
            if (orders.insert(order) != 1) {
                throw new BizException(ErrorCode.SYSTEM_ERROR);
            }
        } catch (DuplicateKeyException ex) {
            ExchangeOrder original = orders.selectByQuoteMessageId(quote.getId());
            if (original == null) {
                throw ex;
            }
            return toSummary(original);
        }

        lockItems(order);
        return toSummary(order);
    }

    /**
     * B09 物品所有者确认直接申请（0 -> 1），返回刷新后的详情。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO confirm(Long orderId, SessionUser actor) {
        Long userId = requireUserId(actor);
        ExchangeOrder order = requireOrder(orderId);
        if (!canConfirmPendingOrder(order, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅物品所有者或技能交付方可确认该流转单");
        }
        assertOrderNotClosed(order);
        OrderStateMachine.assertOrderTransition(order.getOrderStatus(), OrderStateMachine.CONFIRMED);
        if (orders.updateStatusConditionally(order.getId(), order.getOrderStatus(),
                OrderStateMachine.CONFIRMED, null, null) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单状态已变更，请刷新后重试");
        }
        order.setOrderStatus(OrderStateMachine.CONFIRMED);
        notifyCounterparty(order, userId, (to, from) ->
                NotifyTemplates.orderConfirmed(to, from, order.getId(), order.getOrderNo()));
        return assembleDetail(order, actor);
    }

    /**
     * B10 参与双方取消流转单（0/1/2 -> 4），随后按持锁归属释放本单锁定的每一件物品。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO cancel(Long orderId, String reason, SessionUser actor) {
        Long userId = requireUserId(actor);
        ExchangeOrder order = requireOrder(orderId);
        if (!isParticipant(order.getFromUserId(), order.getToUserId(), userId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        assertOrderNotClosed(order);
        OrderStateMachine.assertOrderTransition(order.getOrderStatus(), OrderStateMachine.CANCELLED);
        String closeReason = normalizeCloseReason(reason);
        if (orders.updateStatusConditionally(order.getId(), order.getOrderStatus(),
                OrderStateMachine.CANCELLED, closeReason, null) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单状态已变更，请刷新后重试");
        }
        releaseLockedItems(order);
        order.setOrderStatus(OrderStateMachine.CANCELLED);
        order.setCloseReason(closeReason);
        notifyCounterparty(order, userId, (to, from) ->
                NotifyTemplates.orderCancelled(to, from, order.getId(), order.getOrderNo(), closeReason));
        return assembleDetail(order, actor);
    }

    /**
     * B11 确认完成（2 -> 3），随后核销本单锁定物品。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO finish(Long orderId, SessionUser actor) {
        Long userId = requireUserId(actor);
        ExchangeOrder order = requireOrder(orderId);
        if (!isParticipant(order.getFromUserId(), order.getToUserId(), userId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        assertOrderNotClosed(order);
        if (isSkill(order) && !Integer.valueOf(OrderStateMachine.SKILL_CONFIRMED).equals(order.getServiceProgress())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "技能互助单需对方确认服务交付（service_progress=2）后才能确认完成");
        }
        OrderStateMachine.assertOrderTransition(order.getOrderStatus(), OrderStateMachine.COMPLETED);
        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        if (orders.updateStatusConditionally(order.getId(), order.getOrderStatus(),
                OrderStateMachine.COMPLETED, null, now) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单状态已变更，请刷新后重试");
        }
        items.finishItemsByOrder(order.getId());
        credit.onOrderCompleted(CreditEvent.completed(order.getId(), order.getFromUserId(), order.getToUserId(), now));
        order.setOrderStatus(OrderStateMachine.COMPLETED);
        order.setFinishTime(now);
        notifyCounterparty(order, userId, (to, from) ->
                NotifyTemplates.orderFinished(to, from, order.getId(), order.getOrderNo()));
        return assembleDetail(order, actor);
    }

    /**
     * X10 技能换物单交付推进（submit: 0 -> 1，confirm: 1 -> 2）。
     *
     * <p>校验顺序对齐契约第三章：非技能单 2005 → 交付/确认角色 1003 → 终态 2012 / 非 1、2 态 2005
     * → {@code nextSkillProgress} 越级 2005 → {@code updateServiceProgressConditionally} 返回 0 则 2005。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO completeSkill(OrderSkillCompleteDTO dto, SessionUser actor) {
        Long userId = requireUserId(actor);
        if (dto == null || dto.getOrderId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流转单编号不能为空");
        }
        ExchangeOrder order = requireOrder(dto.getOrderId());
        if (!SETTLEMENT_SKILL.equals(order.getSettlement())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "非技能换物单不支持交付推进");
        }
        String action = trimToNull(dto.getAction());
        if (!ACTION_SUBMIT.equals(action) && !ACTION_CONFIRM.equals(action)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "action 仅支持 submit 或 confirm");
        }
        if (ACTION_SUBMIT.equals(action)) {
            if (!canSubmitSkill(order, userId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "仅技能交付方可提交交付");
            }
        } else if (!canConfirmSkillDelivery(order, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅交付确认方可确认交付");
        }
        assertOrderNotClosed(order);
        Integer status = order.getOrderStatus();
        if (status == null || (status != OrderStateMachine.CONFIRMED && status != OrderStateMachine.PENDING_MEET)) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "流转单未确认或已结束，不能推进交付");
        }

        int expected = order.getServiceProgress() == null
                ? OrderStateMachine.SKILL_PENDING : order.getServiceProgress();
        int target = OrderStateMachine.nextSkillProgress(expected, action);
        if (orders.updateServiceProgressConditionally(order.getId(), expected, target) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "技能交付进度已变更，请刷新后重试");
        }
        order.setServiceProgress(target);
        return assembleDetail(order, actor);
    }

    /**
     * B12 我的流转分页列表（PageHelper 物理分页，样板同 CampusAuthService.listPending）。
     */
    @Override
    public PageResult<OrderSummaryVO> myOrders(Integer orderStatus, PageQuery pageQuery, SessionUser actor) {
        Long userId = requireUserId(actor);
        PageQuery query = pageQuery == null ? new PageQuery() : pageQuery;
        Page<ExchangeOrder> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> orders.selectMyOrders(userId, orderStatus));
        List<OrderSummaryVO> entries = page.stream().map(OrderServiceImpl::toSummary).toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    /**
     * B13 流转单详情（仅参与双方或管理员可见，手工装配脱敏 VO，绝不返回 Entity / verifyCode）。
     */
    @Override
    public OrderDetailVO detail(Long orderId, SessionUser actor) {
        Long userId = requireUserId(actor);
        ExchangeOrder order = requireOrder(orderId);
        if (!isParticipant(order.getFromUserId(), order.getToUserId(), userId)
                && !Const.ROLE_ADMIN.equals(actor.getRole())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return assembleDetail(order, actor);
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    private void lockItems(ExchangeOrder order) {
        for (Long itemId : lockTargets(order)) {
            if (items.lockItemByOrder(itemId, order.getId()) != 1) {
                throw new BizException(ErrorCode.ITEM_LOCKED);
            }
        }
    }

    /**
     * 建单成功后给物品所有者落一条站内通知：留言（B08 message）在此真正投递，
     * 不再被静默丢弃。通知走 {@link NotifySender#sendAfterCommit}（主事务提交后异步投递），
     * 投递失败或异步线程异常都不会回滚成交。
     */
    private void notifyOrderRequest(ExchangeOrder order, Item target, String message) {
        if (order.getToUserId() == null) {
            return;
        }
        notifySender.sendAfterCommit(NotifyTemplates.orderRequest(order.getToUserId(), order.getFromUserId(),
                order.getId(), order.getOrderNo(), target == null ? null : target.getTitle(), message,
                SETTLEMENT_SKILL.equals(order.getSettlement()), order.getRequestKey()));
    }

    /**
     * 通知本单「对方」：收件人恒为另一参与方，操作人自己绝不会收到自己的通知。
     */
    private void notifyCounterparty(ExchangeOrder order, Long actorUserId,
                                    BiFunction<Long, Long, Notify> template) {
        Long target = counterpartyOf(order, actorUserId);
        if (target == null || target.equals(actorUserId)) {
            return;
        }
        notifySender.sendAfterCommit(template.apply(target, actorUserId));
    }

    private static Long counterpartyOf(ExchangeOrder order, Long actorUserId) {
        if (actorUserId == null) {
            return null;
        }
        if (actorUserId.equals(order.getFromUserId())) {
            return order.getToUserId();
        }
        return order.getFromUserId();
    }

    private void releaseLockedItems(ExchangeOrder order) {
        // 释放条件由 SQL 内的 lock_kind='order' AND lock_ref_id=#{orderId} 兜底，禁止无归属解锁
        if (order.getItemId() != null) {
            items.unlockItemByOrder(order.getItemId(), order.getId());
        }
        if (order.getOfferItemId() != null) {
            items.unlockItemByOrder(order.getOfferItemId(), order.getId());
        }
    }

    /** 本单应锁定的物品 ID 升序集合：goods/cash 为 itemId+offerItemId，skill 仅 itemId。 */
    private static List<Long> lockTargets(ExchangeOrder order) {
        TreeSet<Long> targets = new TreeSet<>();
        if (order.getItemId() != null) {
            targets.add(order.getItemId());
        }
        if (!SETTLEMENT_SKILL.equals(order.getSettlement()) && order.getOfferItemId() != null) {
            targets.add(order.getOfferItemId());
        }
        return new ArrayList<>(targets);
    }

    /** B13 详情用 ItemMapper.selectByLockRef 回查本单真实锁定的物品（取消/完成后为空）。 */
    private List<Long> lockedItemIds(Long orderId) {
        if (orderId == null) {
            return new ArrayList<>();
        }
        List<Item> locked = items.selectByLockRef(orderId);
        if (locked == null || locked.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = new ArrayList<>(locked.size());
        for (Item item : locked) {
            if (item != null && item.getId() != null) {
                ids.add(item.getId());
            }
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }

    private static OrderSummaryVO toSummary(ExchangeOrder order) {
        OrderSummaryVO vo = new OrderSummaryVO();
        fillSummary(vo, order);
        vo.setLockedItems(lockTargets(order));
        return vo;
    }

    private OrderDetailVO assembleDetail(ExchangeOrder order, SessionUser actor) {
        OrderDetailVO vo = new OrderDetailVO();
        fillSummary(vo, order);
        vo.setFromUserId(order.getFromUserId());
        vo.setToUserId(order.getToUserId());
        vo.setAppointTime(order.getAppointTime());
        vo.setAppointPlace(order.getAppointPlace());
        vo.setAppointVersion(order.getAppointVersion());
        vo.setFinishTime(order.getFinishTime());
        vo.setServiceProviderId(order.getServiceProviderId());
        vo.setServiceProgress(order.getServiceProgress());
        vo.setServiceTerms(order.getServiceTerms());
        vo.setServiceDue(order.getServiceDue());
        vo.setServiceDelivery(order.getServiceDelivery());
        vo.setCloseReason(order.getCloseReason());
        vo.setLockedItems(lockedItemIds(order.getId()));
        vo.setActorRole(resolveActorRole(order, actor));
        return vo;
    }

    /** 出参绝不含 verifyCode / verifyExpiresAt（B31 才允许返回核销码）。 */
    private static void fillSummary(OrderSummaryVO vo, ExchangeOrder order) {
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setItemId(order.getItemId());
        vo.setOfferItemId(order.getOfferItemId());
        vo.setTradeMode(order.getTradeMode());
        vo.setSettlement(order.getSettlement());
        vo.setDealPrice(order.getDealPrice());
        vo.setOrderStatus(order.getOrderStatus());
        vo.setCreateTime(order.getCreateTime());
    }

    private String resolveActorRole(ExchangeOrder order, SessionUser actor) {
        if (Const.ROLE_ADMIN.equals(actor.getRole())) {
            return ACTOR_ROLE_ADMIN;
        }
        Long userId = actor.getUserId();
        if (isSkill(order) && order.getServiceProviderId() != null
                && order.getServiceProviderId().equals(userId)
                && !userId.equals(order.getFromUserId())) {
            return ACTOR_ROLE_PROVIDER;
        }
        if (userId.equals(order.getFromUserId())) {
            return ACTOR_ROLE_FROM;
        }
        return ACTOR_ROLE_TO;
    }

    /** B09 确认权限：物品所有者；技能单为交付方或物品所有者（契约第三章）。 */
    private static boolean canConfirmPendingOrder(ExchangeOrder order, Long userId) {
        if (isSkill(order) && order.getServiceProviderId() != null
                && order.getServiceProviderId().equals(userId)) {
            return true;
        }
        return userId.equals(order.getToUserId());
    }

    /** X10 submit 权限：技能交付方（未登记时退化为物品所有者）。 */
    private static boolean canSubmitSkill(ExchangeOrder order, Long userId) {
        Long provider = order.getServiceProviderId();
        if (provider != null) {
            return provider.equals(userId);
        }
        return userId.equals(order.getToUserId());
    }

    /** X10 confirm 权限：交付确认方（交付方即发起方时落到物品所有者）。 */
    private static boolean canConfirmSkillDelivery(ExchangeOrder order, Long userId) {
        Long provider = order.getServiceProviderId();
        if (provider != null && provider.equals(order.getFromUserId())) {
            return userId.equals(order.getToUserId());
        }
        return userId.equals(order.getFromUserId());
    }

    private static boolean isSkill(ExchangeOrder order) {
        return SETTLEMENT_SKILL.equals(order.getSettlement());
    }

    private static boolean isParticipant(Long fromUserId, Long toUserId, Long userId) {
        return userId != null && (userId.equals(fromUserId) || userId.equals(toUserId));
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

    /** 目标物/成交物：必须存在、未删除、status=1 在售且未被其他业务占用，否则 2004。 */
    private Item requireLockableItem(Long itemId) {
        Item item = itemId == null ? null : items.selectById(itemId);
        if (item == null
                || Integer.valueOf(1).equals(item.getIsDeleted())
                || !Integer.valueOf(ITEM_STATUS_ON_SALE).equals(item.getStatus())
                || item.getLockKind() != null) {
            throw new BizException(ErrorCode.ITEM_LOCKED);
        }
        return item;
    }

    /** 换取物：必须为本人名下在售物品（非本人 1003 / 非在售 2004）。 */
    private Long requireOfferItemId(Long offerItemId, Long userId) {
        Item offer = items.selectById(offerItemId);
        if (offer == null || Integer.valueOf(1).equals(offer.getIsDeleted())) {
            throw new BizException(ErrorCode.ITEM_LOCKED);
        }
        if (!userId.equals(offer.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "换取物必须为本人名下物品");
        }
        if (!Integer.valueOf(ITEM_STATUS_ON_SALE).equals(offer.getStatus()) || offer.getLockKind() != null) {
            throw new BizException(ErrorCode.ITEM_LOCKED);
        }
        return offer.getId();
    }

    private static Long requireUserId(SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return actor.getUserId();
    }

    private static String normalizeTradeMode(String raw) {
        String value = trimToNull(raw);
        if (TRADE_MODE_EXCHANGE.equals(value) || TRADE_MODE_CONSIGN.equals(value)) {
            return value;
        }
        throw new BizException(ErrorCode.PARAM_ERROR, "流转方式仅支持 exchange 或 consign");
    }

    /** settlement 可选，缺省 goods（契约第二章）。 */
    private static String normalizeSettlement(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return SETTLEMENT_GOODS;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        if (!SETTLEMENT_GOODS.equals(normalized) && !SETTLEMENT_CASH.equals(normalized)
                && !SETTLEMENT_SKILL.equals(normalized)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "结算方式仅支持 goods、cash 或 skill");
        }
        return normalized;
    }

    private static BigDecimal normalizeMoney(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static String normalizeCloseReason(String reason) {
        String value = trimToNull(reason);
        if (value == null) {
            return DEFAULT_CLOSE_REASON;
        }
        return value.length() > CLOSE_REASON_MAX_LENGTH ? value.substring(0, CLOSE_REASON_MAX_LENGTH) : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
