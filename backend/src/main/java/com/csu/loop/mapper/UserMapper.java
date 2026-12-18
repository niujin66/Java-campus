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
    boolean otherUserHasStudentNo(@Param("id") Long id, @Param("studentNo") String studentNo);
    int submitCampusAuth(@Param("id") Long id, @Param("studentNo") String studentNo,
                         @Param("campusEmail") String campusEmail);
    List<User> listPendingCampusAuth();
    int reviewCampusAuth(@Param("id") Long id, @Param("pass") boolean pass,
                         @Param("expectedSubmittedAt") LocalDateTime expectedSubmittedAt);

    int insert(User record);

    int updateById(User record);

    /**
     * 只取最新信用分（B03 发布前置校验）。
     *
     * <p>会话里的 {@link com.csu.loop.vo.SessionUser} 刻意不含 creditScore，
     * 凡需要信用分一律回库查最新值，避免用旧会话快照放行。
     */
    Integer selectCreditScoreById(@Param("id") Long id);

    /** 查询在用公益社团列表（脱敏，供 B18 捐赠申请选择接收社团） */
    List<User> selectActiveClubs();
}
