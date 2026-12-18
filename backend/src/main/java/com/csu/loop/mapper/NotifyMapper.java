package com.csu.loop.mapper;

import com.csu.loop.entity.Notify;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 数据表 notify 基础 Mapper（含 B32 分页筛选、B33 归属内已读、B34 未读数、X04 全量已读）
 */
public interface NotifyMapper {

    Notify selectById(@Param("id") Long id);

    int insert(Notify record);

    int updateById(Notify record);

    /**
     * B32 我的通知分页查询（仅按 user_id 过滤，动态筛选 notify_type / is_read；排序固定 create_time,id 倒序）
     */
    List<Notify> selectMyNotifies(@Param("userId") Long userId,
                                  @Param("notifyType") String notifyType,
                                  @Param("isRead") Integer isRead);

    /**
     * B34 当前用户未读数（只统计本人收件箱）
     */
    long countUnread(@Param("userId") Long userId);

    /**
     * B33 单条已读：归属校验写在 WHERE 内（id + user_id），影响行数为 0 即非本人或不存在
     */
    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * X04 全部已读：可选按 notify_type 收窄，返回本次实际更新行数
     */
    int markAllRead(@Param("userId") Long userId, @Param("notifyType") String notifyType);

    /**
     * B17 按发送人与请求键查重，对齐唯一键 uk_invite_request(sender_id, request_key)
     */
    Notify selectBySenderAndRequestKey(@Param("senderId") Long senderId, @Param("requestKey") String requestKey);

    /**
     * X16 条件更新技能邀约决定并标为已读（仅当受邀人是当前用户且 decision 为 pending 时生效）
     */
    int updateDecisionConditionally(@Param("id") Long id,
                                    @Param("userId") Long userId,
                                    @Param("expectedDecision") String expectedDecision,
                                    @Param("targetDecision") String targetDecision);
}
