package com.csu.loop.mapper;

import com.csu.loop.entity.Skill;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 skill Mapper（含 B14 配额统计、B15 公开检索、B16 互补匹配读取）
 */
public interface SkillMapper {

    Skill selectById(@Param("id") Long id);

    int insert(Skill record);

    int updateById(Skill record);

    /** B14 同用户同方向有效技能数量（上限 3） */
    int countActiveByUserAndType(@Param("userId") Long userId, @Param("skillType") Integer skillType);

    /** B15 有效技能公开列表（支持方向与关键词过滤） */
    List<Skill> selectActivePage(@Param("keywordPattern") String keywordPattern,
                                 @Param("skillType") Integer skillType);

    /** B16 查询某用户全部有效技能用于互补匹配 */
    List<Skill> selectActiveByUser(@Param("userId") Long userId);
}
