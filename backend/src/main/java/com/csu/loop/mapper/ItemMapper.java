package com.csu.loop.mapper;

import com.csu.loop.entity.Item;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * 数据表 item Mapper
 */
public interface ItemMapper {

    Item selectById(@Param("id") Long id);

    int insert(Item record);

    int updateById(Item record);

    /** 捐赠申请占用在售物品：status 1 -> 2，写入 donation 锁标记 */
    int lockForDonation(@Param("itemId") Long itemId,
                        @Param("donationId") Long donationId,
                        @Param("ownerId") Long ownerId,
                        @Param("now") LocalDateTime now);

    /** 审核通过后完成物品：status 2 -> 3，清除 donation 锁标记 */
    int completeDonationItem(@Param("itemId") Long itemId,
                             @Param("donationId") Long donationId,
                             @Param("now") LocalDateTime now);

    /** 驳回后释放原占用：status 2 -> 1，清除 donation 锁标记 */
    int releaseDonationItem(@Param("itemId") Long itemId,
                            @Param("donationId") Long donationId,
                            @Param("now") LocalDateTime now);
}
