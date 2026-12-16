package com.csu.loop.controller;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.notify.NotifyReadDTO;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.NotifyService;
import com.csu.loop.util.Result;
import com.csu.loop.vo.NotifyReadAllVO;
import com.csu.loop.vo.NotifyReadVO;
import com.csu.loop.vo.NotifyVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.UnreadCountVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 站内消息通知 HTTP 层（B32、B33、B34、X04）。
 *
 * <p>操作人一律取自 {@code @RequestAttribute(LoginService.REQUEST_ACCOUNT)} 的会话主体，
 * 接口不接受任何 userId 入参；本层不注入 Mapper，只调用 {@link NotifyService}。</p>
 */
@RestController
@RequestMapping("/api")
public class NotifyController {

    private final NotifyService notifies;

    public NotifyController(NotifyService notifies) {
        this.notifies = notifies;
    }

    /** B32 消息列表（type?、isRead?、page?、pageSize?） */
    @GetMapping("/notify/list")
    public Result<PageResult<NotifyVO>> list(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                             PageQuery query,
                                             @RequestParam(name = "type", required = false) String type,
                                             @RequestParam(name = "isRead", required = false) Integer isRead) {
        return Result.ok(notifies.list(type, isRead, query, account.principal()));
    }

    /** B33 单条标为已读 */
    @PostMapping("/notify/read")
    public Result<NotifyReadVO> read(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                     @Valid @RequestBody NotifyReadDTO request) {
        return Result.ok(notifies.markRead(request.getNotifyId(), account.principal()));
    }

    /** B34 当前用户未读数 */
    @GetMapping("/notify/unreadCount")
    public Result<UnreadCountVO> unreadCount(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account) {
        return Result.ok(notifies.unreadCount(account.principal()));
    }

    /** X04 全部标为已读（type? 收窄） */
    @PostMapping("/notify/readAll")
    public Result<NotifyReadAllVO> readAll(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                           @RequestParam(name = "type", required = false) String type) {
        return Result.ok(notifies.markAllRead(type, account.principal()));
    }
}
