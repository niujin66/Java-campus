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
    int addCreditScore(@Param("id") Long id, @Param("delta") int delta);

    int updateById(User record);
}
