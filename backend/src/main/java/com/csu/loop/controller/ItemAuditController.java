package com.csu.loop.controller;

import com.csu.loop.aspect.OperLog;
import com.csu.loop.dto.ItemAuditRequest;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.ItemAuditService;
import com.csu.loop.service.ItemAuditService.BatchResult;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Result;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.PendingItemVO;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/item")
public class ItemAuditController {
    private final ItemAuditService audits;

    public ItemAuditController(ItemAuditService audits) {
        this.audits = audits;
    }

    @GetMapping("/pending")
    public Result<PageResult<PendingItemVO>> pending(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
            PageQuery query, @RequestParam(required = false) String campus, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(audits.listPending(account.principal(), query, campus));
    }

    @PostMapping("/audit")
    @OperLog(type = "item_audit", desc = "管理员批量审核物品")
    public Result<BatchResult> decide(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @Valid @RequestBody ItemAuditRequest request) {
        return Result.ok(audits.decide(account.principal(), request));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> malformedRequest() {
        return Result.fail(ErrorCode.PARAM_ERROR, "审核请求格式无效");
    }
}
