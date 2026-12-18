package com.csu.loop.mapper;

import com.csu.loop.entity.Skill;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 skill Mapper
 */
public interface SkillMapper {

    Skill selectById(@Param("id") Long id);

    int insert(Skill record);

    int updateById(Skill record);

    /** 统计用户某方向的有效技能数量 */
    long countActiveByUserAndType(@Param("userId") Long userId, @Param("skillType") Integer skillType);

    /** 查询用户指定状态的技能 */
    List<Skill> selectByUserIdAndStatus(@Param("userId") Long userId, @Param("status") Integer status);

    /** 公开列表总数（仅有效技能） */
    long countActive(@Param("keyword") String keyword,
                     @Param("skillType") Integer skillType,
                     @Param("level") String level);

    /** 公开列表分页（仅有效技能） */
    List<Skill> selectActivePage(@Param("keyword") String keyword,
                                 @Param("skillType") Integer skillType,
                                 @Param("level") String level,
                                 @Param("offset") int offset,
                                 @Param("size") int size);

    /** 公开列表全量（用于互补过滤） */
    List<Skill> selectActiveList(@Param("keyword") String keyword,
                                 @Param("skillType") Integer skillType,
                                 @Param("level") String level);

    /** 仅本人可关闭有效技能 */
    int closeByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);
}
