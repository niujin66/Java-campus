package com.csu.loop.controller;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.donation.DonationApplyDTO;
import com.csu.loop.dto.donation.DonationAuditDTO;
import com.csu.loop.dto.donation.DonationDistributeDTO;
import com.csu.loop.service.DonationService;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.util.Result;
import com.csu.loop.vo.ClubOptionVO;
import com.csu.loop.vo.DonationAuditResultVO;
import com.csu.loop.vo.DonationDistributeResultVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.DonationVerifyVO;
import com.csu.loop.vo.PageResult;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 闲置快捐通道 HTTP 层（B18～B21、X11、X12、X17）
 */
@RestController
@RequestMapping("/api")
public class DonationController {

    private static final MediaType XLSX_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final DonationService donations;

    public DonationController(DonationService donations) {
        this.donations = donations;
    }

    /** B18 提交捐赠申请（学生） */
    @PostMapping("/donation/apply")
    public Result<DonationSummaryVO> apply(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                           @Valid @RequestBody DonationApplyDTO request) {
        return Result.ok(donations.apply(request, account.principal()));
    }

    /** B19 捐赠列表（社团仅查本社团 / 学生仅查本人 / 管理员全局） */
    @GetMapping("/donation/list")
    public Result<PageResult<DonationSummaryVO>> list(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                      PageQuery query,
                                                      @RequestParam(name = "auditStatus", required = false) Integer auditStatus) {
        return Result.ok(donations.list(auditStatus, query, account.principal()));
    }

    /** B20 社团审核捐赠（pass=true 须正数实收<=申报，pass=false 须理由并释放占用） */
    @PostMapping("/donation/audit")
    public Result<DonationAuditResultVO> audit(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                               @Valid @RequestBody DonationAuditDTO request) {
        return Result.ok(donations.audit(request, account.principal()));
    }

    /** B21 下载捐赠电子凭证 PDF（同一捐赠保持同号） */
    @GetMapping("/donation/certificate/{id}")
    public ResponseEntity<byte[]> certificate(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                              @PathVariable("id") Long id) {
        byte[] bytes = donations.certificatePdf(id, account.principal());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("donation-certificate-" + id + ".pdf", StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    /** X11 社团登记累计发放数量（expectedTotal 乐观锁 + requestKey 幂等） */
    @PostMapping("/donation/distribute")
    public Result<DonationDistributeResultVO> distribute(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                         @Valid @RequestBody DonationDistributeDTO request) {
        return Result.ok(donations.distribute(request, account.principal()));
    }

    /** X12 凭证公开验真（免登录放行，返回脱敏字段） */
    @GetMapping("/donation/verify")
    public Result<DonationVerifyVO> verify(@RequestParam(name = "token", required = false) String token) {
        return Result.ok(donations.verify(token));
    }

    /** X17 社团/管理员导出捐赠发放台账 XLSX */
    @GetMapping("/donation/ledger")
    public ResponseEntity<byte[]> ledger(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                         @RequestParam(name = "startDate", required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                         @RequestParam(name = "endDate", required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        byte[] bytes = donations.exportLedger(startDate, endDate, account.principal());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("donation-ledger.xlsx", StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    /** 辅助只读接口：获取在用公益社团清单 */
    @GetMapping("/donation/clubs")
    public Result<List<ClubOptionVO>> clubs(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account) {
        return Result.ok(donations.clubs());
    }
}
