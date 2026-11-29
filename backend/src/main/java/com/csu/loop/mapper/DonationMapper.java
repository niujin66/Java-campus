package com.csu.loop.mapper;

import com.csu.loop.entity.Donation;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 donation 基础 Mapper
 */
public interface DonationMapper {

    Donation selectById(@Param("id") Long id);

    int insert(Donation record);

    int updateById(Donation record);
}
