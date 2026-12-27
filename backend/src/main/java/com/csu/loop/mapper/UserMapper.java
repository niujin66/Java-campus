package com.csu.loop.mapper;

import com.csu.loop.entity.User;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据表 user 基础 Mapper
 */
public interface UserMapper {

    User selectById(@Param("id") Long id);
    User selectByUsername(@Param("username") String username);
    User selectAuthStateById(@Param("id") Long id);
    boolean hasPublishRestriction(@Param("userId") Long userId);
    boolean otherUserHasStudentNo(@Param("id") Long id, @Param("studentNo") String studentNo);
    int submitCampusAuth(@Param("id") Long id, @Param("studentNo") String studentNo,
                         @Param("campusEmail") String campusEmail);
    List<User> listPendingCampusAuth();
    int reviewCampusAuth(@Param("id") Long id, @Param("pass") boolean pass,
                         @Param("expectedSubmittedAt") LocalDateTime expectedSubmittedAt);

    int insert(User record);

    int updateById(User record);

    /**
     * B03 读取已认证、启用中的学生信用分。事务内调用会锁定该账号至提交，
     * 事务外的前置检查在语句结束后释放锁，不跨越图片上传。
     *
     * <p>会话里的 {@link com.csu.loop.vo.SessionUser} 刻意不含 creditScore，
     * 凡需要信用分一律回库查最新值，避免用旧会话快照放行。
     */
    Integer selectCreditScoreById(@Param("id") Long id);

    /** 查询在用公益社团列表（脱敏，供捐赠申请选择接收社团） */
    List<User> selectActiveClubs();

    // ================= 模块（十三）个人中心与信用档案增量方法 =================

    /** B43/B45：只取个人资料白名单列，刻意不查 password / campus_email。 */
    User selectProfileById(@Param("id") Long id);

    /** B44：只取本人 BCrypt 散列用于核对原密码，绝不向接口回传。 */
    String selectPasswordById(@Param("id") Long id);

    /** B45：白名单四字段更新，WHERE 只允许本人主键。 */
    int updateProfile(@Param("id") Long id,
                      @Param("realName") String realName,
                      @Param("college") String college,
                      @Param("campus") String campus,
                      @Param("contact") String contact);

    /** B44：仅更新 BCrypt 散列，WHERE 只允许本人主键。 */
    int updatePassword(@Param("id") Long id, @Param("password") String password);

    /** B43：在售发布 = owner_id=本人 且 status=1 且 is_deleted=0。 */
    long countOnSaleItems(@Param("ownerId") Long ownerId);

    /** B43：进行中流转 = 本人为 from/to 且 order_status IN (0,1,2)。 */
    long countOngoingOrders(@Param("userId") Long userId);

    /** X06：本人最近几笔信用流水，按时间倒序。 */
    List<com.csu.loop.entity.CreditLog> selectRecentCreditLogs(@Param("userId") Long userId, @Param("limit") int limit);

    /** 信用模块：原子增减信用分（COALESCE 防历史空值）。 */
    int addCreditScore(@Param("id") Long id, @Param("delta") int delta);
}
