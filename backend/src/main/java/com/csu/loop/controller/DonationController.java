package com.csu.loop.controller;

import com.csu.loop.dto.DonationApplyDTO;
import com.csu.loop.dto.DonationAuditDTO;
import com.csu.loop.dto.DonationDistributeDTO;
import com.csu.loop.dto.DonationQuery;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.DonationService;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.DistributeVO;
import com.csu.loop.vo.DonationApplyVO;
import com.csu.loop.vo.DonationAuditVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.VerifyPublicVO;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 闲置快捐模块控制器（B18–B21、X11、X12、X17）。
 */
@RestController
@RequestMapping("/api/donation")
public class DonationController {

    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final DonationService donationService;

    public DonationController(DonationService donationService) {
        this.donationService = donationService;
    }

    /** B18 申请捐赠 */
    @PostMapping("/apply")
    public Result<DonationApplyVO> apply(@Valid @RequestBody DonationApplyDTO dto, HttpSession session) {
        return donationService.apply(dto, PermissionUtil.requireVerifiedStudent(session));
    }

    /** B19 捐赠列表 */
    @GetMapping("/list")
    public Result<PageResult<DonationSummaryVO>> list(
            @RequestParam(value = "page", required = false) String page,
            @RequestParam(value = "pageSize", required = false) String pageSize,
            @RequestParam(value = "auditStatus", required = false) String auditStatus,
            HttpSession session) {
        SessionUser user = PermissionUtil.requireLogin(session);
        DonationQuery query = new DonationQuery();
        if (page != null && !page.isBlank()) {
            query.setPage(parseInt(page, "page"));
        }
        if (pageSize != null && !pageSize.isBlank()) {
            query.setPageSize(parseInt(pageSize, "pageSize"));
        }
        if (auditStatus != null && !auditStatus.isBlank()) {
            query.setAuditStatus(parseInt(auditStatus, "auditStatus"));
        }
        return donationService.list(query, user);
    }

    /** B20 审核捐赠 */
    @PostMapping("/audit")
    public Result<DonationAuditVO> audit(@Valid @RequestBody DonationAuditDTO dto, HttpSession session) {
        return donationService.audit(dto, PermissionUtil.requireLogin(session));
    }

    /** B21 下载捐赠凭证 PDF */
    @GetMapping("/certificate/{id}")
    public void certificate(@PathVariable("id") String id,
                            HttpSession session,
                            HttpServletResponse response) throws IOException {
        SessionUser user = PermissionUtil.requireLogin(session);
        Long donationId = parseLong(id, "捐赠申请ID");
        byte[] pdf = donationService.downloadCert(donationId, user);
        response.setContentType(PDF_CONTENT_TYPE);
        response.setHeader("Content-Disposition",
                "attachment; filename=\"donation-certificate-" + donationId + ".pdf\"");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf);
        response.flushBuffer();
    }

    /** X11 发放登记 */
    @PostMapping("/distribute")
    public Result<DistributeVO> distribute(@Valid @RequestBody DonationDistributeDTO dto, HttpSession session) {
        return donationService.distribute(dto, PermissionUtil.requireLogin(session));
    }

    /** X12 公开验真（无需登录） */
    @GetMapping("/verify")
    public Result<VerifyPublicVO> verify(@RequestParam(value = "token", required = false) String token) {
        return donationService.verify(token);
    }

    /** X17 导出台账 XLSX */
    @GetMapping("/ledger")
    public void ledger(@RequestParam(value = "startDate", required = false) String startDate,
                       @RequestParam(value = "endDate", required = false) String endDate,
                       HttpSession session,
                       HttpServletResponse response) throws IOException {
        SessionUser user = PermissionUtil.requireLogin(session);
        LocalDate start = parseDate(startDate, "开始日期");
        LocalDate end = parseDate(endDate, "结束日期");
        byte[] xlsx = donationService.exportLedger(start, end, user);
        response.setContentType(XLSX_CONTENT_TYPE);
        response.setHeader("Content-Disposition",
                "attachment; filename=\"donation-ledger-" + start + "_" + end + ".xlsx\"");
        response.setContentLength(xlsx.length);
        response.getOutputStream().write(xlsx);
        response.flushBuffer();
    }

    private LocalDate parseDate(String text, String label) {
        if (text == null || text.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + "不能为空");
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + "格式应为 yyyy-MM-dd");
        }
    }

    private Integer parseInt(String text, String label) {
        try {
            return Integer.valueOf(text.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为整数");
        }
    }

    private Long parseLong(String text, String label) {
        try {
            long value = Long.parseLong(text.trim());
            if (value <= 0) {
                throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为正整数");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为正整数");
        }
    }
}
