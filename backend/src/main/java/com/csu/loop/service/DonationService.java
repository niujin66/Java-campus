package com.csu.loop.service;

import com.csu.loop.dto.DonationApplyDTO;
import com.csu.loop.dto.DonationAuditDTO;
import com.csu.loop.dto.DonationDistributeDTO;
import com.csu.loop.dto.DonationQuery;
import com.csu.loop.util.Result;
import com.csu.loop.vo.DistributeVO;
import com.csu.loop.vo.DonationApplyVO;
import com.csu.loop.vo.DonationAuditVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.VerifyPublicVO;

import java.time.LocalDate;

/**
 * 闲置快捐模块服务（B18–B21、X11、X12、X17）。
 */
public interface DonationService {

    /** B18 申请捐赠（锁定在售物品） */
    Result<DonationApplyVO> apply(DonationApplyDTO dto, SessionUser user);

    /** B19 捐赠列表（社团按 club_id 隔离，管理员全站） */
    Result<PageResult<DonationSummaryVO>> list(DonationQuery query, SessionUser user);

    /** B20 审核捐赠（通过登记实收并出证，驳回必须填理由并释放物品） */
    Result<DonationAuditVO> audit(DonationAuditDTO dto, SessionUser user);

    /** X11 发放登记（expectedTotal 乐观锁、requestKey 幂等） */
    Result<DistributeVO> distribute(DonationDistributeDTO dto, SessionUser user);

    /** B21 下载捐赠凭证 PDF（捐赠人本人或所属社团） */
    byte[] downloadCert(Long id, SessionUser user);

    /** X12 公开验真（严格脱敏） */
    Result<VerifyPublicVO> verify(String token);

    /** X17 导出台账 XLSX（所属社团或管理员） */
    byte[] exportLedger(LocalDate startDate, LocalDate endDate, SessionUser user);
}
