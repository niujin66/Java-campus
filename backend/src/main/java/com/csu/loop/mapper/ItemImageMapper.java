package com.csu.loop.mapper;

import com.csu.loop.entity.ItemImage;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 item_image 基础 Mapper
 */
public interface ItemImageMapper {

    ItemImage selectById(@Param("id") Long id);

    int insert(ItemImage record);

    int updateById(ItemImage record);
}
