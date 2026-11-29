package com.csu.loop.mapper;

import com.csu.loop.entity.Skill;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 skill 基础 Mapper
 */
public interface SkillMapper {

    Skill selectById(@Param("id") Long id);

    int insert(Skill record);

    int updateById(Skill record);
}
