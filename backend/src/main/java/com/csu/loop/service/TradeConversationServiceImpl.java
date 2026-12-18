package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.notify.ConversationActionDTO;
import com.csu.loop.entity.ExchangeOrder;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.TradeMessage;
import com.csu.loop.entity.TradeThread;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.ExchangeOrderMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.TradeMessageMapper;
import com.csu.loop.mapper.TradeThreadMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.ConversationActionVO;
import com.csu.loop.vo.ConversationDetailVO;
import com.csu.loop.vo.ConversationVO;
import com.csu.loop.vo.MessageVO;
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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * 交易会话与结构化报价业务实现（X08、X09）。
 *
 * <p>四条并发铁律（全部由 schema 冻结的唯一键 + 条件更新承担）：</p>
 * <ol>
 *   <li><b>会话不重复</b>：{@code uk_trade_thread(item_id, initiator_id, owner_id)}——
 *       先 {@code selectByUniqueKey} 复用，插入撞键再回查复用；</li>
 *   <li><b>消息不重复</b>：{@code uk_message_request(thread_id, sender_id, request_key)}——
 *       同一 requestKey 重试返回原消息，不再插一条；</li>
 *   <li><b>报价版本不倒退</b>：{@code uk_thread_quote_version(thread_id, quote_version)} 挡住并发同版本报价，
 *       {@code expectedVersion} + {@code WHERE version = #{expectedVersion}} 的 CAS 决定唯一赢家，输家 2017；</li>
 *   <li><b>成交单唯一</b>：接受报价走 {@link OrderService#createFromQuote}，由 {@code uk_order_quote} 与
 *       {@code selectByQuoteMessageId} 保证「同一报价永远只出一张单」，重复接受按幂等成功回显。</li>
 * </ol>
 *
 * <p>接受报价前额外校验（概要设计 X09 失效规则）：目标物品被占用 → 2004；
 * 加急收（{@code listing_kind='wanted'}）已过 {@code urgent_until} → <b>2016</b>；
 * 报价非当前版本 → 2017；权限不符 → 1003。</p>
 */
@Service
public class TradeConversationServiceImpl implements TradeConversationService {

    private static final String ACTION_SEND = "send";
    private static final String ACTION_QUOTE = "quote";
    private static final String ACTION_ACCEPT = "accept";
    private static final String ACTION_REJECT = "reject";
    private static final String ACTION_WITHDRAW = "withdraw";

    private static final String KIND_TEXT = "text";
    private static final String KIND_QUOTE = "quote";

    private static final String SETTLEMENT_GOODS = "goods";
    private static final String SETTLEMENT_CASH = "cash";
    private static final String SETTLEMENT_SKILL = "skill";

    private static final String LISTING_KIND_WANTED = "wanted";
    private static final int ITEM_STATUS_ON_SALE = 1;
    private static final int ITEM_NOT_DELETED = 0;
    private static final int INITIAL_VERSION = 0;
    private static final int MONEY_SCALE = 2;
    private static final BigDecimal MONEY_MAX = new BigDecimal("99999999.99");
    private static final int PREVIEW_MAX_LENGTH = 80;

    private static final DateTimeFormatter MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String QUOTE_INVALID_HINT = "报价已失效或不是当前有效报价，请刷新会话后重试";

    private final TradeThreadMapper threads;
    private final TradeMessageMapper messages;
    private final ExchangeOrderMapper orders;
    private final ItemMapper items;
    private final UserMapper users;
    private final OrderService orderService;
    private final NotifySender notifySender;

    public TradeConversationServiceImpl(TradeThreadMapper threads, TradeMessageMapper messages,
                                        ExchangeOrderMapper orders, ItemMapper items, UserMapper users,
                                        OrderService orderService, NotifySender notifySender) {
        this.threads = threads;
        this.messages = messages;
        this.orders = orders;
        this.items = items;
        this.users = users;
        this.orderService = orderService;
        this.notifySender = notifySender;
    }

    // ------------------------------------------------------------------ X08

    @Override
    public PageResult<ConversationVO> list(PageQuery pageQuery, SessionUser actor) {
        Long userId = requireUserId(actor);
        PageQuery query = pageQuery == null ? new PageQuery() : pageQuery;
        Page<TradeThread> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> threads.selectMine(userId));
        List<ConversationVO> entries = page.stream().map(thread -> toConversation(thread, userId)).toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    @Override
    public ConversationDetailVO detail(Long conversationId, PageQuery pageQuery, SessionUser actor) {
        Long userId = requireUserId(actor);
        TradeThread thread = requireParticipantThread(conversationId, userId);
        PageQuery query = pageQuery == null ? new PageQuery() : pageQuery;
        Page<TradeMessage> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> messages.selectHistory(thread.getId()));
        List<MessageVO> history = page.stream().map(TradeConversationServiceImpl::toMessage).toList();
        PageResult<MessageVO> result = new PageResult<>(history, page.getTotal(), page.getPages(),
                page.getPageNum(), page.getPageSize());
        return new ConversationDetailVO(toConversation(thread, userId), result);
    }

    // ------------------------------------------------------------------ X09

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ConversationActionVO act(ConversationActionDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        Long userId = requireUserId(actor);
        if (dto == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请求体不能为空");
        }
        String requestKey = trimToNull(dto.getRequestKey());
        if (requestKey == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 不能为空");
        }
        String action = trimToNull(dto.getAction());
        if (action == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "action 不能为空");
        }
        return switch (action) {
            case ACTION_SEND -> send(dto, userId, requestKey);
            case ACTION_QUOTE -> quote(dto, userId, requestKey);
            case ACTION_ACCEPT -> accept(dto, actor, userId);
            case ACTION_REJECT -> reject(dto, userId, requestKey);
            case ACTION_WITHDRAW -> withdraw(dto, userId, requestKey);
            default -> throw new BizException(ErrorCode.PARAM_ERROR,
                    "action 仅支持 send、quote、accept、reject、withdraw");
        };
    }

    /** action=send：建/复用会话后投递一条文本消息（会话成交后仍允许继续沟通面交细节）。 */
    private ConversationActionVO send(ConversationActionDTO dto, Long userId, String requestKey) {
        String content = trimToNull(dto.getContent());
        if (content == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "消息内容不能为空");
        }
        TradeThread thread = resolveThreadForSend(dto, userId);
        ConversationActionVO replayed = replay(thread, userId, requestKey, KIND_TEXT);
        if (replayed != null) {
            return replayed;
        }
        TradeMessage message = newMessage(thread, userId, requestKey, KIND_TEXT);
        message.setContent(content);
        InsertOutcome outcome = insertMessage(message, thread, userId, requestKey);
        if (!outcome.inserted()) {
            return replayVo(thread, outcome.message());
        }
        threads.touchLastMessage(thread.getId(), LocalDateTime.now(DateUtil.ZONE_SHANGHAI));
        return new ConversationActionVO(thread.getId(), outcome.message().getId(), versionOf(thread), thread.getOrderId());
    }

    /**
     * action=quote：推进协商版本并落一条报价消息。
     *
     * <p>顺序是刻意的：<b>先按 requestKey 回放，再校验版本</b>。同一 requestKey 的重试必须拿回原报价
     * （而不是因为版本已经推进就变成 2017）——这正是 {@code uk_message_request} 存在的意义，
     * 也是「响应丢失后重试」唯一的正确语义。</p>
     *
     * <p>新提交则先插报价消息（带 {@code quote_version=targetVersion}，由 {@code uk_thread_quote_version}
     * 挡住并发同版本），再用 {@code WHERE version = #{expectedVersion}} 的 CAS 推进会话版本；
     * CAS 失败即 2017 并整体回滚。</p>
     */
    private ConversationActionVO quote(ConversationActionDTO dto, Long userId, String requestKey) {
        TradeThread thread = requireParticipantThread(dto.getConversationId(), userId);
        ConversationActionVO replayed = replay(thread, userId, requestKey, KIND_QUOTE);
        if (replayed != null) {
            return replayed;
        }
        if (thread.getOrderId() != null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "会话已成交，不能再发起新报价");
        }
        int expected = requireExpectedVersion(dto);
        assertVersion(thread, expected);

        String settlement = normalizeSettlement(dto.getSettlement());
        int targetVersion = expected + 1;
        TradeMessage message = newMessage(thread, userId, requestKey, KIND_QUOTE);
        message.setQuoteVersion(targetVersion);
        message.setSettlement(settlement);
        applyQuoteTerms(message, dto, settlement, userId);

        InsertOutcome outcome = insertMessage(message, thread, userId, requestKey);
        if (!outcome.inserted()) {
            // 同一 requestKey 的重复提交：返回原报价消息，不再推进版本
            return replayVo(thread, outcome.message());
        }
        if (threads.updateQuotePointerConditionally(thread.getId(), expected, targetVersion,
                outcome.message().getId(), LocalDateTime.now(DateUtil.ZONE_SHANGHAI)) != 1) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "报价版本已变化，请刷新会话后重试");
        }
        return new ConversationActionVO(thread.getId(), outcome.message().getId(), targetVersion, thread.getOrderId());
    }

    /**
     * action=accept：接受当前有效报价并同事务生成**已确认**流转单。
     *
     * <p>幂等基础是 {@code uk_order_quote} + {@code selectByQuoteMessageId}：同一报价重复接受
     * 永远命中同一张单；版本 CAS 只用于保证会话版本单调推进。</p>
     */
    private ConversationActionVO accept(ConversationActionDTO dto, SessionUser actor, Long userId) {
        TradeThread thread = requireParticipantThread(dto.getConversationId(), userId);
        int expected = requireExpectedVersion(dto);
        assertVersion(thread, expected);
        TradeMessage quote = requireQuoteInThread(dto.getQuoteId(), thread);
        if (userId.equals(quote.getSenderId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能接受对方发出的报价");
        }
        if (!quote.getId().equals(thread.getLatestQuoteId())) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, QUOTE_INVALID_HINT);
        }

        // 会话已成交：同一报价按幂等成功回显，其它情况一律 2005
        if (thread.getOrderId() != null) {
            ExchangeOrder existing = orders.selectByQuoteMessageId(quote.getId());
            if (existing != null && existing.getId().equals(thread.getOrderId())) {
                return new ConversationActionVO(thread.getId(), null, versionOf(thread), existing.getId());
            }
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "会话已成交，不能重复接受报价");
        }

        Item target = requireAcceptableItem(thread.getItemId());
        OrderSummaryVO order = orderService.createFromQuote(thread, quote, actor);
        int targetVersion = expected + 1;
        if (threads.updateOrderConditionally(thread.getId(), expected, targetVersion,
                order.getOrderId(), LocalDateTime.now(DateUtil.ZONE_SHANGHAI)) != 1) {
            // 并发接受：另一终端已推进版本；若最终成交的是同一张单，则按幂等成功回显
            TradeThread latest = threads.selectById(thread.getId());
            if (latest != null && order.getOrderId().equals(latest.getOrderId())) {
                return new ConversationActionVO(thread.getId(), null, versionOf(latest), order.getOrderId());
            }
            throw new BizException(ErrorCode.VERSION_CONFLICT, "会话版本已变化，请刷新后重试");
        }

        // 通知报价发出方（成交条件已整体复制到正式单）；通知投递失败/异步异常都不影响成交
        Long quoteSender = quote.getSenderId();
        if (quoteSender != null && !quoteSender.equals(userId)) {
            notifySender.sendAfterCommit(NotifyTemplates.quoteAccepted(quoteSender, userId,
                    order.getOrderId(), order.getOrderNo(), target == null ? null : target.getTitle()));
        }
        return new ConversationActionVO(thread.getId(), null, targetVersion, order.getOrderId());
    }

    /** action=reject：接收方拒绝当前有效报价（清空报价指针 + 版本 +1，落一条留痕消息）。 */
    private ConversationActionVO reject(ConversationActionDTO dto, Long userId, String requestKey) {
        TradeThread thread = requireParticipantThread(dto.getConversationId(), userId);
        if (thread.getOrderId() != null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "会话已成交，不能再拒绝报价");
        }
        int expected = requireExpectedVersion(dto);
        assertVersion(thread, expected);
        TradeMessage quote = requireQuoteInThread(dto.getQuoteId(), thread);
        if (userId.equals(quote.getSenderId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能拒绝自己发出的报价");
        }
        if (!quote.getId().equals(thread.getLatestQuoteId())) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, QUOTE_INVALID_HINT);
        }
        return clearQuote(thread, userId, requestKey, expected, "已拒绝对方 V" + quote.getQuoteVersion() + " 报价");
    }

    /** action=withdraw：报价发出方撤回本人当前有效报价。 */
    private ConversationActionVO withdraw(ConversationActionDTO dto, Long userId, String requestKey) {
        TradeThread thread = requireParticipantThread(dto.getConversationId(), userId);
        if (thread.getOrderId() != null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "会话已成交，不能再撤回报价");
        }
        int expected = requireExpectedVersion(dto);
        assertVersion(thread, expected);
        TradeMessage quote = thread.getLatestQuoteId() == null ? null : messages.selectById(thread.getLatestQuoteId());
        if (quote == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "当前没有可撤回的有效报价");
        }
        if (!userId.equals(quote.getSenderId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能撤回本人发出的报价");
        }
        return clearQuote(thread, userId, requestKey, expected, "已撤回本人 V" + quote.getQuoteVersion() + " 报价");
    }

    /** 拒绝/撤回共用：CAS 清空报价指针 + 版本 +1 + 落一条文本留痕（旧报价行保留）。 */
    private ConversationActionVO clearQuote(TradeThread thread, Long userId, String requestKey,
                                            int expected, String trace) {
        ConversationActionVO replayed = replay(thread, userId, requestKey, KIND_TEXT);
        if (replayed != null) {
            return replayed;
        }
        int targetVersion = expected + 1;
        TradeMessage message = newMessage(thread, userId, requestKey, KIND_TEXT);
        message.setContent(trace);
        InsertOutcome outcome = insertMessage(message, thread, userId, requestKey);
        if (!outcome.inserted()) {
            return replayVo(thread, outcome.message());
        }
        if (threads.clearQuotePointerConditionally(thread.getId(), expected, targetVersion,
                LocalDateTime.now(DateUtil.ZONE_SHANGHAI)) != 1) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "协商版本已变化，请刷新会话后重试");
        }
        return new ConversationActionVO(thread.getId(), outcome.message().getId(), targetVersion, thread.getOrderId());
    }

    // ------------------------------------------------------------------ 内部实现

    /** 会话定位：给了 conversationId 就校验参与方；否则按 itemId + 双方复用/新建（uk_trade_thread）。 */
    private TradeThread resolveThreadForSend(ConversationActionDTO dto, Long userId) {
        if (dto.getConversationId() != null) {
            return requireParticipantThread(dto.getConversationId(), userId);
        }
        Long itemId = dto.getItemId();
        if (itemId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "首次会话必须提供 itemId 或 conversationId");
        }
        Item item = items.selectById(itemId);
        if (item == null || Integer.valueOf(1).equals(item.getIsDeleted())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "物品不存在或已下架，无法发起会话");
        }
        Long ownerId = item.getOwnerId();
        if (ownerId == null || ownerId.equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能与自己发起会话");
        }
        TradeThread existing = threads.selectByUniqueKey(itemId, userId, ownerId);
        if (existing != null) {
            return existing;
        }
        TradeThread created = new TradeThread();
        created.setItemId(itemId);
        created.setInitiatorId(userId);
        created.setOwnerId(ownerId);
        created.setVersion(INITIAL_VERSION);
        created.setLastMessageTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));
        try {
            if (threads.insert(created) != 1) {
                throw new BizException(ErrorCode.SYSTEM_ERROR);
            }
        } catch (DuplicateKeyException ex) {
            // 并发首条消息：撞 uk_trade_thread 后回查复用同一会话
            TradeThread original = threads.selectByUniqueKey(itemId, userId, ownerId);
            if (original == null) {
                throw ex;
            }
            return original;
        }
        return created;
    }

    private TradeMessage newMessage(TradeThread thread, Long userId, String requestKey, String kind) {
        TradeMessage message = new TradeMessage();
        message.setThreadId(thread.getId() == null ? null : thread.getId().intValue());
        message.setSenderId(userId);
        message.setRequestKey(requestKey);
        message.setKind(kind);
        return message;
    }

    /**
     * 插入消息并区分「真的插入了」与「同一 requestKey 的重试回放」。
     *
     * <p>撞 {@code uk_message_request} 说明是同一次提交的重试 → 回查原消息按回放处理（调用方不得再推进版本、
     * 不得再刷新最近消息时间）；撞 {@code uk_thread_quote_version} 说明并发写入了同一报价版本 → 2017。</p>
     */
    private InsertOutcome insertMessage(TradeMessage message, TradeThread thread, Long userId, String requestKey) {
        try {
            if (messages.insert(message) != 1) {
                throw new BizException(ErrorCode.SYSTEM_ERROR);
            }
            return new InsertOutcome(message, true);
        } catch (DuplicateKeyException ex) {
            TradeMessage original = messages.selectByRequestKey(thread.getId(), userId, requestKey);
            if (original != null) {
                return new InsertOutcome(original, false);
            }
            throw new BizException(ErrorCode.VERSION_CONFLICT, "报价版本已变化，请刷新会话后重试");
        }
    }

    /** 重试回放：以库中最新会话状态回显 version / orderId，避免用旧快照误导前端按钮状态。 */
    private ConversationActionVO replayVo(TradeThread thread, TradeMessage message) {
        TradeThread latest = threads.selectById(thread.getId());
        TradeThread source = latest == null ? thread : latest;
        return new ConversationActionVO(source.getId(), message.getId(), versionOf(source), source.getOrderId());
    }

    /**
     * requestKey 幂等回放：命中同一条消息即回放原结果（不推进任何状态）。
     *
     * <p>{@code uk_message_request(thread_id, sender_id, request_key)} 是「一次提交一条消息」的唯一保证，
     * 因此同一个 key 只能对应同一种动作：key 被别的动作（文本 vs 报价）占用说明客户端复用了 key，
     * 属于入参错误（1001），而不是静默回放一条语义不同的消息。</p>
     *
     * @return 命中回放时返回出参；未命中返回 {@code null}（调用方继续走新提交分支）
     */
    private ConversationActionVO replay(TradeThread thread, Long userId, String requestKey, String expectedKind) {
        TradeMessage replayed = messages.selectByRequestKey(thread.getId(), userId, requestKey);
        if (replayed == null) {
            return null;
        }
        if (!expectedKind.equals(replayed.getKind())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 已用于其它类型的消息，请更换后重试");
        }
        return replayVo(thread, replayed);
    }

    /** 消息插入结果：{@code inserted=false} 表示这是同一 requestKey 的重试回放。 */
    private record InsertOutcome(TradeMessage message, boolean inserted) {
    }

    /** 报价分支字段校验：cash 金额为正；goods 换取物须本人名下在售；skill 必填服务约定。 */
    private void applyQuoteTerms(TradeMessage message, ConversationActionDTO dto, String settlement, Long userId) {
        switch (settlement) {
            case SETTLEMENT_CASH -> {
                BigDecimal price = normalizeMoney(dto.getDealPrice());
                if (price == null || price.signum() <= 0 || price.compareTo(MONEY_MAX) > 0) {
                    throw new BizException(ErrorCode.PRICE_INVALID, "现金报价必须为大于 0 且不超过 99999999.99 的金额");
                }
                message.setDealPrice(price);
            }
            case SETTLEMENT_GOODS -> {
                if (dto.getOfferItemId() == null) {
                    throw new BizException(ErrorCode.PARAM_ERROR, "换物报价必须提供本人名下在售的换取物编号");
                }
                message.setOfferItemId(requireOfferItem(dto.getOfferItemId(), userId));
            }
            case SETTLEMENT_SKILL -> {
                String terms = trimToNull(dto.getServiceTerms());
                if (terms == null) {
                    throw new BizException(ErrorCode.PARAM_ERROR, "技能报价必须填写服务内容与交付约定");
                }
                message.setServiceTerms(terms);
                message.setServiceDue(parseDateTime(dto.getServiceDue(), "交付期限"));
                message.setServiceDelivery(trimToNull(dto.getServiceDelivery()));
            }
            default -> throw new BizException(ErrorCode.PARAM_ERROR, "结算方式仅支持 goods、cash 或 skill");
        }
    }

    /** 换取物：必须为本人名下在售且未被占用（非本人 1003 / 非在售或已占用 2004）。 */
    private Long requireOfferItem(Long offerItemId, Long userId) {
        Item offer = items.selectById(offerItemId);
        if (offer == null || Integer.valueOf(1).equals(offer.getIsDeleted())) {
            throw new BizException(ErrorCode.ITEM_LOCKED, "换取物不存在或已下架");
        }
        if (!userId.equals(offer.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "换取物必须为本人名下物品");
        }
        if (!Integer.valueOf(ITEM_STATUS_ON_SALE).equals(offer.getStatus()) || offer.getLockKind() != null) {
            throw new BizException(ErrorCode.ITEM_LOCKED, "换取物当前不可用于交换");
        }
        return offer.getId();
    }

    /**
     * 接受报价前的目标物品二次校验（概要设计 X09 失效规则）：
     * 物品不存在/不在售/已被占用 → 2004；加急收已过截止 → <b>2016</b>。
     */
    private Item requireAcceptableItem(Long itemId) {
        Item item = itemId == null ? null : items.selectById(itemId);
        if (item == null || Integer.valueOf(1).equals(item.getIsDeleted())) {
            throw new BizException(ErrorCode.ITEM_LOCKED, "目标物品不存在或已下架");
        }
        if (LISTING_KIND_WANTED.equals(item.getListingKind()) && item.getUrgentUntil() != null
                && item.getUrgentUntil().isBefore(LocalDateTime.now(DateUtil.ZONE_SHANGHAI))) {
            throw new BizException(ErrorCode.URGENT_EXPIRED);
        }
        if (!Integer.valueOf(ITEM_STATUS_ON_SALE).equals(item.getStatus()) || item.getLockKind() != null) {
            throw new BizException(ErrorCode.ITEM_LOCKED);
        }
        return item;
    }

    private TradeMessage requireQuoteInThread(Long quoteId, TradeThread thread) {
        if (quoteId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "报价消息编号不能为空");
        }
        TradeMessage quote = messages.selectById(quoteId);
        if (quote == null || quote.getThreadId() == null || thread.getId() == null
                || thread.getId().intValue() != quote.getThreadId()) {
            throw new BizException(ErrorCode.FORBIDDEN, "报价不属于当前会话");
        }
        if (!KIND_QUOTE.equals(quote.getKind())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该消息不是结构化报价，无法接受或拒绝");
        }
        return quote;
    }

    private TradeThread requireParticipantThread(Long conversationId, Long userId) {
        if (conversationId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "会话编号不能为空");
        }
        TradeThread thread = threads.selectById(conversationId);
        if (thread == null) {
            // 保持"资源不存在不泄露"口径
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "会话不存在或不可见");
        }
        if (!isParticipant(thread, userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅会话参与双方可访问该会话");
        }
        return thread;
    }

    private static boolean isParticipant(TradeThread thread, Long userId) {
        return userId != null && (userId.equals(thread.getInitiatorId()) || userId.equals(thread.getOwnerId()));
    }

    private static int requireExpectedVersion(ConversationActionDTO dto) {
        if (dto.getExpectedVersion() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "expectedVersion 不能为空");
        }
        return dto.getExpectedVersion();
    }

    private static void assertVersion(TradeThread thread, int expected) {
        if (versionOf(thread) != expected) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "协商版本已变化，请刷新会话后重试");
        }
    }

    private static int versionOf(TradeThread thread) {
        return thread.getVersion() == null ? INITIAL_VERSION : thread.getVersion();
    }

    private static Long requireUserId(SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return actor.getUserId();
    }

    private static String normalizeSettlement(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "报价必须提供结算方式 settlement");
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

    /** 交付期限线格式 yyyy-MM-dd HH:mm:ss，宽容接受 ISO-8601 与分钟精度；非法一律 1001。 */
    private static LocalDateTime parseDateTime(String raw, String fieldName) {
        String text = trimToNull(raw);
        if (text == null) {
            return null;
        }
        String normalized = text.replace('T', ' ');
        for (DateTimeFormatter formatter : new DateTimeFormatter[]{DateUtil.DATETIME_FMT, MINUTE_FMT}) {
            try {
                return LocalDateTime.parse(normalized, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种格式
            }
        }
        throw new BizException(ErrorCode.PARAM_ERROR, fieldName + "格式应为 yyyy-MM-dd HH:mm:ss");
    }

    private ConversationVO toConversation(TradeThread thread, Long me) {
        Long peerId = me.equals(thread.getInitiatorId()) ? thread.getOwnerId() : thread.getInitiatorId();
        User peer = peerId == null ? null : users.selectById(peerId);
        Item item = thread.getItemId() == null ? null : items.selectById(thread.getItemId());
        TradeMessage latest = thread.getId() == null ? null : messages.selectLatestByThread(thread.getId());
        return new ConversationVO(thread.getId(), thread.getItemId(), thread.getInitiatorId(), thread.getOwnerId(),
                versionOf(thread), thread.getLatestQuoteId(), thread.getLastMessageTime(), thread.getOrderId(),
                peerId, peerName(peer), item == null ? null : item.getTitle(), item == null ? null : item.getPrice(),
                latest == null ? null : latest.getKind(), latest == null ? null : latest.getSenderId(),
                latest == null ? null : NotifyTemplates.truncate(latest.getContent(), PREVIEW_MAX_LENGTH));
    }

    private static String peerName(User peer) {
        if (peer == null) {
            return null;
        }
        return peer.getRealName() == null || peer.getRealName().isBlank() ? peer.getUsername() : peer.getRealName();
    }

    private static MessageVO toMessage(TradeMessage message) {
        return new MessageVO(message.getId(), message.getSenderId(), message.getKind(), message.getContent(),
                message.getQuoteVersion(), message.getSettlement(), message.getDealPrice(), message.getOfferItemId(),
                message.getServiceTerms(), message.getCreateTime(), message.getServiceDue(),
                message.getServiceDelivery());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
