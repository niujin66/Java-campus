package com.csu.loop.mapper;

import com.csu.loop.entity.Item;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 item 基础 Mapper
 */
public interface ItemMapper {

    Item selectById(@Param("id") Long id);

    int insert(Item record);

    int updateById(Item record);
}
