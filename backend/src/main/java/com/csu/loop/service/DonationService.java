package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.donation.DonationApplyDTO;
import com.csu.loop.dto.donation.DonationAuditDTO;
import com.csu.loop.dto.donation.DonationDistributeDTO;
import com.csu.loop.vo.ClubOptionVO;
import com.csu.loop.vo.DonationAuditResultVO;
import com.csu.loop.vo.DonationDistributeResultVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.DonationVerifyVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;

import java.time.LocalDate;
import java.util.List;

/**
 * 闲置快捐通道服务契约（B18～B21、X11、X12、X17）
 */
public interface DonationService {

    /** B18 提交捐赠申请（锁定本人空闲物品） */
    DonationSummaryVO apply(DonationApplyDTO dto, SessionUser actor);

    /** B19 按角色作用域分页查询捐赠列表 */
    PageResult<DonationSummaryVO> list(Integer auditStatus, PageQuery query, SessionUser actor);

    /** B20 社团现场核验审核（通过签发凭证 / 驳回释放占用） */
    DonationAuditResultVO audit(DonationAuditDTO dto, SessionUser actor);

    /** B21 生成或重下载捐赠电子凭证 PDF（复用同一凭证编号） */
    byte[] certificatePdf(Long donationId, SessionUser actor);

    /** X11 社团登记累计发放数量（expectedTotal 乐观锁 + requestKey 幂等） */
    DonationDistributeResultVO distribute(DonationDistributeDTO dto, SessionUser actor);

    /** X12 凭证公开验真（脱敏视图） */
    DonationVerifyVO verify(String token);

    /** X17 社团/管理员导出捐赠发放台账 XLSX */
    byte[] exportLedger(LocalDate startDate, LocalDate endDate, SessionUser actor);

    /** 获取可接收捐赠的在用公益社团清单 */
    List<ClubOptionVO> clubs();
}
