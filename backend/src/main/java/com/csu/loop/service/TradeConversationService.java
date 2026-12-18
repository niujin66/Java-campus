package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.notify.ConversationActionDTO;
import com.csu.loop.vo.ConversationActionVO;
import com.csu.loop.vo.ConversationDetailVO;
import com.csu.loop.vo.ConversationVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;

/**
 * 交易会话与结构化报价业务接口契约（X08、X09）。
 *
 * <p>契约真源：{@code docs/03-设计/03-01_..._概要设计_V1.5.docx} 第四章 X08／X09、
 * 关键接口详述「4、从会话报价到正式单」与 UI 15；表结构以 {@code sql/schema.sql} 为准
 * （{@code uk_trade_thread}、{@code uk_message_request}、{@code uk_thread_quote_version}、
 * {@code uk_order_quote} 四个唯一键是本模块并发正确性的全部依据）。</p>
 */
public interface TradeConversationService {

    /** X08 会话清单（当前用户参与，按最近消息时间倒序分页） */
    PageResult<ConversationVO> list(PageQuery pageQuery, SessionUser actor);

    /** X08 单个会话 + 历史消息分页（非参与方 1003；会话不存在 2005） */
    ConversationDetailVO detail(Long conversationId, PageQuery pageQuery, SessionUser actor);

    /** X09 统一动作：send / quote / accept / reject / withdraw */
    ConversationActionVO act(ConversationActionDTO dto, SessionUser actor);
}
