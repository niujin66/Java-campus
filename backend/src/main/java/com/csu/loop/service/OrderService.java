package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.order.OrderCreateDTO;
import com.csu.loop.dto.order.OrderSkillCompleteDTO;
import com.csu.loop.entity.TradeMessage;
import com.csu.loop.entity.TradeThread;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;

/**
 * 双模式流转业务接口契约（B08～B13、X10 及会话成交入口）
 */
public interface OrderService {

    /** B08 直接发起流转单（待确认 0） */
    OrderSummaryVO createDirect(OrderCreateDTO dto, SessionUser actor);

    /** X09 会话接受最新报价后同事务生成已确认流转单（已确认 1） */
    OrderSummaryVO createFromQuote(TradeThread thread, TradeMessage quote, SessionUser actor);

    /** B09 物品所有者确认直接申请（0 -> 1） */
    OrderDetailVO confirm(Long orderId, SessionUser actor);

    /** B10 参与双方取消流转单（0/1/2 -> 4，按 lock_kind/lock_ref_id 精确解锁） */
    OrderDetailVO cancel(Long orderId, String reason, SessionUser actor);

    /** B11 确认完成（2 -> 3，建议后续统一与 B30 扫码核销共用完成逻辑） */
    OrderDetailVO finish(Long orderId, SessionUser actor);

    /** X10 技能换物单交付推进（submit: 0 -> 1, confirm: 1 -> 2） */
    OrderDetailVO completeSkill(OrderSkillCompleteDTO dto, SessionUser actor);

    /** B12 我的流转分页列表 */
    PageResult<OrderSummaryVO> myOrders(Integer orderStatus, PageQuery pageQuery, SessionUser actor);

    /** B13 流转单详情（仅参与双方可见，不含 verifyCode） */
    OrderDetailVO detail(Long orderId, SessionUser actor);
}
