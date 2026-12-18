package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.Notify;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.vo.NotifyReadAllVO;
import com.csu.loop.vo.NotifyReadVO;
import com.csu.loop.vo.NotifyVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.UnreadCountVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 站内消息通知业务实现（B32、B33、B34、X04）。
 *
 * <p>实现口径：</p>
 * <ul>
 *   <li><b>只认会话主体</b>：所有查询/更新的 {@code userId} 均来自 {@link SessionUser}，
 *       请求里夹带 userId 也无法影响归属条件（SQL 的 {@code WHERE} 里就带 {@code user_id}）；</li>
 *   <li><b>已读越权统一 1003</b>：B33 的更新语句把 {@code user_id} 放进 WHERE，
 *       影响行数 0 即「非本人或不存在」，统一按 1003 返回，不额外区分以避免泄露他人记录是否存在；</li>
 *   <li><b>筛选值白名单</b>：{@code type} 只接受 {@code order/audit/credit/system}，
 *       {@code isRead} 只接受 0/1，非法值一律 1001（避免拼错的筛选条件静默返回空列表）；</li>
 *   <li>分页沿用 PageHelper 物理分页样板（见 {@code CampusAuthService.listPending}）。</li>
 * </ul>
 */
@Service
public class NotifyServiceImpl implements NotifyService {

    /** notify.notify_type 的冻结值域（schema 注释） */
    private static final Set<String> NOTIFY_TYPES = Set.of("order", "audit", "credit", "system");
    private static final int READ = 1;

    private final NotifyMapper notifications;

    public NotifyServiceImpl(NotifyMapper notifications) {
        this.notifications = notifications;
    }

    @Override
    public PageResult<NotifyVO> list(String notifyType, Integer isRead, PageQuery pageQuery, SessionUser actor) {
        Long userId = requireUserId(actor);
        String type = normalizeType(notifyType);
        Integer read = normalizeReadFlag(isRead);
        PageQuery query = pageQuery == null ? new PageQuery() : pageQuery;
        Page<Notify> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> notifications.selectMyNotifies(userId, type, read));
        List<NotifyVO> entries = page.stream().map(NotifyServiceImpl::toView).toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    @Override
    public NotifyReadVO markRead(Long notifyId, SessionUser actor) {
        Long userId = requireUserId(actor);
        if (notifyId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "通知编号不能为空");
        }
        if (notifications.markRead(notifyId, userId) != 1) {
            // 非本人或该通知不存在：统一 1003，不区分存在性
            throw new BizException(ErrorCode.FORBIDDEN, "该通知不存在或不属于当前用户");
        }
        return new NotifyReadVO(notifyId, READ);
    }

    @Override
    public UnreadCountVO unreadCount(SessionUser actor) {
        return new UnreadCountVO(notifications.countUnread(requireUserId(actor)));
    }

    @Override
    public NotifyReadAllVO markAllRead(String notifyType, SessionUser actor) {
        Long userId = requireUserId(actor);
        return new NotifyReadAllVO(notifications.markAllRead(userId, normalizeType(notifyType)));
    }

    // ------------------------------------------------------------------ 内部实现

    private static NotifyVO toView(Notify notify) {
        return new NotifyVO(notify.getId(), notify.getTitle(), notify.getContent(), notify.getNotifyType(),
                notify.getIsRead(), notify.getCreateTime(), notify.getRefId(), notify.getDecision());
    }

    private static Long requireUserId(SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return actor.getUserId();
    }

    private static String normalizeType(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        if (!NOTIFY_TYPES.contains(normalized)) {
            throw new BizException(ErrorCode.PARAM_ERROR,
                    "type 仅支持 order、audit、credit 或 system");
        }
        return normalized;
    }

    private static Integer normalizeReadFlag(Integer isRead) {
        if (isRead == null) {
            return null;
        }
        if (isRead != 0 && isRead != 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "isRead 仅支持 0 或 1");
        }
        return isRead;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
