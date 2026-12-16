package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.vo.NotifyReadAllVO;
import com.csu.loop.vo.NotifyReadVO;
import com.csu.loop.vo.NotifyVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.UnreadCountVO;

/**
 * 站内消息通知业务接口契约（B32、B33、B34、X04）。
 *
 * <p>契约真源：{@code docs/03-设计/03-01_..._概要设计_V1.5.docx} 第四章 B32～B34、X04 与
 * 「数据投影与敏感字段」中的 {@code NotifyView}。四条接口都只操作**当前登录用户自己的收件箱**
 * （操作人一律取自会话主体，接口不接受任何 userId 入参）。</p>
 */
public interface NotifyService {

    /** B32 消息列表（可选 type / isRead 筛选，分页倒序） */
    PageResult<NotifyVO> list(String notifyType, Integer isRead, PageQuery pageQuery, SessionUser actor);

    /** B33 单条标为已读（归属校验：非本人或不存在一律 1003，不区分存在性） */
    NotifyReadVO markRead(Long notifyId, SessionUser actor);

    /** B34 当前用户未读数 */
    UnreadCountVO unreadCount(SessionUser actor);

    /** X04 全部标为已读（可选按 type 收窄），返回本次实际更新行数 */
    NotifyReadAllVO markAllRead(String notifyType, SessionUser actor);
}
