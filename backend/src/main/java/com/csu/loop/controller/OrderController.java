package com.csu.loop.controller;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.order.OrderActionDTO;
import com.csu.loop.dto.order.OrderCancelDTO;
import com.csu.loop.dto.order.OrderCreateDTO;
import com.csu.loop.dto.order.OrderSkillCompleteDTO;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.OrderService;
import com.csu.loop.util.Result;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderSummaryVO;
import com.csu.loop.vo.PageResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 双模式流转模块 HTTP 层（B08～B13、X10）
 *
 * <p>操作人一律取自 {@code @RequestAttribute(LoginService.REQUEST_ACCOUNT)} 的会话主体，
 * 严禁接受前端传入的 userId；本层不注入任何 Mapper，只调用 {@link OrderService}。</p>
 */
@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    /** B08 直接发起流转单 */
    @PostMapping("/order/create")
    public Result<OrderSummaryVO> create(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                         @Valid @RequestBody OrderCreateDTO request) {
        return Result.ok(orders.createDirect(request, account.principal()));
    }

    /** B09 物品所有者确认直接申请（0 -> 1） */
    @PostMapping("/order/confirm")
    public Result<OrderDetailVO> confirm(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                         @Valid @RequestBody OrderActionDTO request) {
        return Result.ok(orders.confirm(request.getOrderId(), account.principal()));
    }

    /** B10 参与双方取消流转单（0/1/2 -> 4） */
    @PostMapping("/order/cancel")
    public Result<OrderDetailVO> cancel(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @Valid @RequestBody OrderCancelDTO request) {
        return Result.ok(orders.cancel(request.getOrderId(), request.getReason(), account.principal()));
    }

    /** B11 确认完成（2 -> 3） */
    @PostMapping("/order/finish")
    public Result<OrderDetailVO> finish(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @Valid @RequestBody OrderActionDTO request) {
        return Result.ok(orders.finish(request.getOrderId(), account.principal()));
    }

    /** X10 技能互助交付推进（submit: 0 -> 1, confirm: 1 -> 2） */
    @PostMapping("/order/skill/complete")
    public Result<OrderDetailVO> completeSkill(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                               @Valid @RequestBody OrderSkillCompleteDTO request) {
        return Result.ok(orders.completeSkill(request, account.principal()));
    }

    /** B12 我的流转分页列表 */
    @GetMapping("/order/my")
    public Result<PageResult<OrderSummaryVO>> my(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                 PageQuery query,
                                                 @RequestParam(name = "orderStatus", required = false) Integer orderStatus) {
        return Result.ok(orders.myOrders(orderStatus, query, account.principal()));
    }

    /** B13 流转单详情（仅参与双方可见，不含 verifyCode） */
    @GetMapping("/order/detail")
    public Result<OrderDetailVO> detail(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @RequestParam(name = "orderId", required = false) Long orderId) {
        if (orderId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流转单编号不能为空");
        }
        return Result.ok(orders.detail(orderId, account.principal()));
    }
}
