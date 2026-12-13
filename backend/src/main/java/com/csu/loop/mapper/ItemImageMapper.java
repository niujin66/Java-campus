package com.csu.loop.mapper;

import com.csu.loop.entity.ItemImage;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 数据表 item_image 基础 Mapper
 */
public interface ItemImageMapper {

    ItemImage selectById(@Param("id") Long id);

    int insert(ItemImage record);

    int updateById(ItemImage record);

    /**
     * 按物品取图片，sort_no 升序（0 为封面）。
     * 用于 B07 详情相册与 B04 追加图片前统计已有张数 / 计算新的 sort_no 起点。
     */
    List<ItemImage> selectByItemId(@Param("itemId") Long itemId);

    /**
     * 按物品编号批量取图片，用于 B06 列表一次回填多件物品的相册（避免 N+1）。
     * 调用方必须保证 {@code itemIds} 非空。
     */
    List<ItemImage> selectByItemIds(@Param("itemIds") Collection<Long> itemIds);
}
