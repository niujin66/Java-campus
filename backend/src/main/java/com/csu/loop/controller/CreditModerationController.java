package com.csu.loop.controller;

import com.csu.loop.aspect.OperLog;
import com.csu.loop.dto.CreditModerationRequests.Appeal;
import com.csu.loop.dto.CreditModerationRequests.Decision;
import com.csu.loop.dto.CreditModerationRequests.Dictionary;
import com.csu.loop.dto.CreditModerationRequests.PublishCheck;
import com.csu.loop.dto.CreditModerationRequests.Report;
import com.csu.loop.dto.CreditModerationRequests.Review;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.CreditArchiveService;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.PublicationPolicyService;
import com.csu.loop.service.ReportModerationService;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.CreditModerationViews.*;
import com.csu.loop.vo.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Locale;

@RestController
@RequestMapping("/api")
public class CreditModerationController {
    private final CreditArchiveService credit;
    private final ReportModerationService moderation;
    private final PublicationPolicyService publication;

    public CreditModerationController(CreditArchiveService credit, ReportModerationService moderation,
                                      PublicationPolicyService publication) {
        this.credit = credit;
        this.moderation = moderation;
        this.publication = publication;
    }

    @GetMapping("/credit/log")
    public Result<PageResult<CreditEntry>> ledger(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                 PageQuery query, @RequestParam(required = false) @Size(max = 30) String reasonType,
                                                 HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(credit.list(account.principal().getUserId(), query, optionalFilter(reasonType)));
    }

    @GetMapping("/credit/policy")
    public Result<PublicationPolicy> policy(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(publication.policy(account.principal(), account.creditScore()));
    }

    @PostMapping("/credit/publish-check")
    public Result<Void> checkPublication(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                         @Valid @RequestBody PublishCheck request) {
        publication.requirePublishable(account.principal(), request.categoryIds());
        return Result.ok(null);
    }

    @PostMapping("/credit/appeal")
    @OperLog(type = "credit_appeal", desc = "提交积分申诉")
    public Result<ReportState> appeal(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @Valid @RequestBody Appeal request) {
        return Result.ok(credit.appeal(account.principal().getUserId(), request));
    }

    @GetMapping("/review/list")
    public Result<PageResult<ReviewView>> reviews(@RequestParam @Positive Long userId, PageQuery query) {
        return Result.ok(credit.reviews(userId, query));
    }

    @GetMapping("/review/eligibility")
    public Result<ReviewEligibility> eligibility(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                 @RequestParam @Positive Long orderId, HttpServletResponse response) {
        PermissionUtil.checkRole(account.principal(), Const.ROLE_STUDENT);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(credit.eligibility(account.principal().getUserId(), orderId));
    }

    @GetMapping("/review/orders")
    public Result<PageResult<CompletedOrder>> completedOrders(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account, PageQuery query,
            HttpServletResponse response) {
        PermissionUtil.checkRole(account.principal(), Const.ROLE_STUDENT);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(credit.completedOrders(account.principal().getUserId(), query));
    }

    @PostMapping("/review/submit")
    @OperLog(type = "order_review", desc = "提交流转评价")
    public Result<ReviewCreated> submit(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @Valid @RequestBody Review request) {
        PermissionUtil.checkRole(account.principal(), Const.ROLE_STUDENT);
        return Result.ok(credit.review(account.principal().getUserId(), request));
    }

    @PostMapping("/report/create")
    @OperLog(type = "item_report", desc = "提交物品举报")
    public Result<ReportState> report(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @Valid @RequestBody Report request) {
        return Result.ok(moderation.create(account.principal(), request));
    }

    @GetMapping("/admin/report/list")
    public Result<PageResult<ReportView>> reports(
            @RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account, PageQuery query,
            @RequestParam(required = false) @Min(0) @Max(2) Integer handleStatus,
            @RequestParam(required = false) @Size(max = 30) String reportType, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        String type = optionalFilter(reportType);
        return Result.ok(moderation.list(account.principal(), query, handleStatus,
                type == null ? null : type.toUpperCase(Locale.ROOT)));
    }

    @PostMapping("/admin/report/handle")
    @OperLog(type = "report_handle", desc = "处理举报或积分申诉")
    public Result<ReportState> handle(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @Valid @RequestBody Decision request) {
        return Result.ok(moderation.decide(account.principal(), request));
    }

    @PostMapping("/admin/dict/{type}")
    @OperLog(type = "category_dict", desc = "维护物品分类")
    public Result<Object> dictionary(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @PathVariable String type, @Valid @RequestBody Dictionary request) {
        return Result.ok(publication.dictionary(account.principal(), type, request));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class, HandlerMethodValidationException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> badRequest() {
        return Result.fail(ErrorCode.PARAM_ERROR);
    }

    private static String optionalFilter(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
