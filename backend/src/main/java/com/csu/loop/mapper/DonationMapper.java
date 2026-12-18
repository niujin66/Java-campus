package com.csu.loop.mapper;

import com.csu.loop.entity.Donation;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据表 donation Mapper
 */
public interface DonationMapper {

    Donation selectById(@Param("id") Long id);

    int insert(Donation record);

    int updateById(Donation record);

    int countByCertificateNo(@Param("certificateNo") String certificateNo);

    int countByVerifyToken(@Param("verifyToken") String verifyToken);

    /** 审核通过：仅所属社团且待审状态可更新，audit_status 0 -> 1 */
    int approveAudit(@Param("id") Long id,
                     @Param("clubId") Long clubId,
                     @Param("auditUser") String auditUser,
                     @Param("auditTime") LocalDateTime auditTime,
                     @Param("auditRemark") String auditRemark,
                     @Param("receivedQty") Integer receivedQty,
                     @Param("certificateNo") String certificateNo,
                     @Param("verifyToken") String verifyToken);

    /** 审核驳回：仅所属社团且待审状态可更新，audit_status 0 -> 2 */
    int rejectAudit(@Param("id") Long id,
                    @Param("clubId") Long clubId,
                    @Param("auditUser") String auditUser,
                    @Param("auditTime") LocalDateTime auditTime,
                    @Param("auditRemark") String auditRemark);

    /** 发放登记：乐观锁校验 expectedTotal 且累计不得超过实收，追加 JSON 日志 */
    int addDistribution(@Param("id") Long id,
                        @Param("qty") int qty,
                        @Param("expectedTotal") int expectedTotal,
                        @Param("by") String by,
                        @Param("dest") String dest,
                        @Param("requestKey") String requestKey,
                        @Param("afterTotal") int afterTotal,
                        @Param("timeText") String timeText,
                        @Param("now") LocalDateTime now);

    Donation selectByVerifyToken(@Param("verifyToken") String verifyToken);

    long countList(@Param("clubId") Long clubId, @Param("auditStatus") Integer auditStatus);

    List<Donation> selectList(@Param("clubId") Long clubId,
                              @Param("auditStatus") Integer auditStatus,
                              @Param("offset") int offset,
                              @Param("size") int size);

    List<Donation> selectForLedger(@Param("clubId") Long clubId,
                                   @Param("startTime") LocalDateTime startTime,
                                   @Param("endTime") LocalDateTime endTime);
}
