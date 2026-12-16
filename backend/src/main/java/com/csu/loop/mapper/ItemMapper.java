package com.csu.loop.mapper;

import com.csu.loop.entity.Item;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 item Mapper（含流转单条件锁与按持锁归属安全解锁）
 */
public interface ItemMapper {

    Item selectById(@Param("id") Long id);

    int insert(Item record);

    int updateById(Item record);

    /**
     * 流转单条件锁物：仅当 status=1、未逻辑删除且未被其他业务占用时锁定
     */
    int lockItemByOrder(@Param("itemId") Long itemId, @Param("orderId") Long orderId);

    /**
     * 按持锁归属安全解锁：仅释放由当前流转单锁定的物品
     */
    int unlockItemByOrder(@Param("itemId") Long itemId, @Param("orderId") Long orderId);

    /**
     * 核销完成：将由当前流转单锁定的物品置为 3(已完成) 并清空锁元信息
     */
    int finishItemsByOrder(@Param("orderId") Long orderId);

    /**
     * 按持锁归属回查本单实际锁定的物品（只读，供 B13 详情装配 lockedItems）
     */
    List<Item> selectByLockRef(@Param("orderId") Long orderId);
}
