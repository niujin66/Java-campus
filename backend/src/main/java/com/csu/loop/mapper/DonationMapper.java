package com.csu.loop.mapper;

import com.csu.loop.entity.Donation;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据表 donation Mapper（含 B19 权限列表、B20 审核 CAS、X11 发放 CAS、X12 令牌验真、X17 台账导出）
 */
public interface DonationMapper {

    Donation selectById(@Param("id") Long id);

    int insert(Donation record);

    int updateById(Donation record);

    /** B19 分范围列表（社团仅本社团 / 捐赠人仅本人 / 管理员全局） */
    List<Donation> selectListByScope(@Param("clubId") Long clubId,
                                     @Param("donorId") Long donorId,
                                     @Param("auditStatus") Integer auditStatus);

    /** X12 凭证公开验真令牌查询 */
    Donation selectByVerifyToken(@Param("verifyToken") String verifyToken);

    /** B20 审核条件更新（仅待审状态下本接收社团可审核） */
    int updateAuditConditionally(@Param("id") Long id,
                               @Param("clubId") Long clubId,
                               @Param("expectedStatus") Integer expectedStatus,
                               @Param("targetStatus") Integer targetStatus,
                               @Param("auditUser") String auditUser,
                               @Param("auditTime") LocalDateTime auditTime,
                               @Param("auditRemark") String auditRemark,
                               @Param("receivedQty") Integer receivedQty,
                               @Param("certificateNo") String certificateNo,
                               @Param("verifyToken") String verifyToken);

    /** X11 分批发放累计数量 CAS 更新 */
    int updateDistributionConditionally(@Param("id") Long id,
                                      @Param("clubId") Long clubId,
                                      @Param("expectedTotal") Integer expectedTotal,
                                      @Param("distributedTotal") Integer distributedTotal,
                                      @Param("distributedAt") LocalDateTime distributedAt,
                                      @Param("distributionLog") String distributionLog);

    /** X17 社团/管理员捐赠台账导出查询 */
    List<Donation> selectLedgerRows(@Param("clubId") Long clubId,
                                    @Param("startTime") LocalDateTime startTime,
                                    @Param("endTime") LocalDateTime endTime);
}
