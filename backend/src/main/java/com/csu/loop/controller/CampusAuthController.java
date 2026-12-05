package com.csu.loop.controller;

import com.csu.loop.aspect.OperLog;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.auth.CampusAuthRequest;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.CampusAuthService;
import com.csu.loop.service.CampusAuthService.ApplicationStatus;
import com.csu.loop.service.CampusAuthService.ReviewResult;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.vo.AuthReviewVO;
import com.csu.loop.vo.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api")
public class CampusAuthController {

    private final CampusAuthService campusAuth;

    public CampusAuthController(CampusAuthService campusAuth) {
        this.campusAuth = campusAuth;
    }

    @GetMapping("/auth/code")
    public Result<CodeCooldown> codeStatus(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                           HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(new CodeCooldown(campusAuth.codeResendAfter(account.principal())));
    }

    @PostMapping("/auth/code")
    public Result<CodeExpiry> sendCode(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                       @Valid @RequestBody CampusAuthRequest.SendCode request) {
        return Result.ok(new CodeExpiry(campusAuth.sendCode(account, request)));
    }

    @PostMapping("/auth/verify")
    public Result<ApplicationStatus> submit(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
            @Valid @RequestBody CampusAuthRequest.Verify request) {
        return Result.ok(campusAuth.submit(account, request));
    }

    @GetMapping("/admin/auth/pending")
    public Result<PageResult<AuthReviewVO>> pending(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
            PageQuery query, HttpServletResponse response) {
        PermissionUtil.checkRole(account.principal(), Const.ROLE_ADMIN);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(campusAuth.listPending(account.principal(), query));
    }

    @PostMapping("/admin/auth/review")
    @OperLog(type = "campus_identity_review", desc = "管理员复核校园身份")
    public Result<ReviewResult> review(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
            @RequestHeader(name = "X-Auth-Submitted-At", required = false) String submittedAt,
            @Valid @RequestBody CampusAuthRequest.Review request) {
        PermissionUtil.checkRole(account.principal(), Const.ROLE_ADMIN);
        return Result.ok(campusAuth.review(account.principal(), request, parseSubmittedAt(submittedAt)));
    }

    private static LocalDateTime parseSubmittedAt(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.PARAM_ERROR, "复核版本格式无效");
        }
    }

    public record CodeExpiry(int expiresIn) {}

    public record CodeCooldown(long resendAfter) {}
}
