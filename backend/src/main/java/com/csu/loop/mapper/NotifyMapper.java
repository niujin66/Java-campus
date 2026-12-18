package com.csu.loop.mapper;

import com.csu.loop.entity.Notify;
import org.apache.ibatis.annotations.Param;

/**
 * 数据表 notify 基础 Mapper
 */
public interface NotifyMapper {

    Notify selectById(@Param("id") Long id);

    int insert(Notify record);

    int updateById(Notify record);

    /** 按发起人与幂等键查询邀约通知 */
    Notify selectBySenderAndRequestKey(@Param("senderId") Long senderId,
                                       @Param("requestKey") String requestKey);

    /** 仅受邀人可将待处理邀约更新为 accept / decline，并标记已读 */
    int updateDecisionIfPending(@Param("id") Long id,
                                @Param("userId") Long userId,
                                @Param("decision") String decision);
}
