package com.csu.loop.controller;

import com.csu.loop.dto.order.OrderAppointDTO;
import com.csu.loop.dto.order.OrderVerifyDTO;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.AppointService;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Result;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderQrCodeVO;
import com.csu.loop.vo.OrderVerifyResultVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 预约面交与扫码核销 HTTP 层（B29、B30、B31）
 *
 * <p>操作人一律取自 {@code @RequestAttribute(LoginService.REQUEST_ACCOUNT)} 的会话主体，
 * 严禁接受前端传入的 userId；本层不注入任何 Mapper，只调用 {@link AppointService}。</p>
 */
@RestController
@RequestMapping("/api")
public class AppointController {

    private final AppointService appoints;

    public AppointController(AppointService appoints) {
        this.appoints = appoints;
    }

    /** B29 提交预约 / 改约（1/2 → 2，版本 +1，旧二维码立即失效） */
    @PostMapping("/order/appoint")
    public Result<OrderDetailVO> appoint(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                         @Valid @RequestBody OrderAppointDTO request) {
        return Result.ok(appoints.appoint(request, account.principal()));
    }

    /** B31 获取当前版本核销码与二维码（仅本单双方可见） */
    @GetMapping("/order/qrcode")
    public Result<OrderQrCodeVO> qrcode(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @RequestParam(name = "orderId", required = false) Long orderId) {
        if (orderId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流转单编号不能为空");
        }
        return Result.ok(appoints.qrCode(orderId, account.principal()));
    }

    /** B30 现场扫码核销（2 → 3；重复扫当前码幂等回显，不重复计分） */
    @PostMapping("/order/verify")
    public Result<OrderVerifyResultVO> verify(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                              @Valid @RequestBody OrderVerifyDTO request) {
        return Result.ok(appoints.verify(request, account.principal()));
    }
}
