package com.csu.loop.mapper;

import com.csu.loop.entity.User;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 user 基础 Mapper
 */
public interface UserMapper {

    User selectById(@Param("id") Long id);

    int insert(User record);

    int updateById(User record);
}
