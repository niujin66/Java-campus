package com.csu.loop.vo;

/**
 * B43 / B45 个人资料出参（白名单投影）。
 *
 * <p>只包含：昵称、真实姓名、脱敏学号、学院、校区、联系方式、角色、认证状态、
 * 信用分、信用等级，以及横向三项统计（信用分 / 在售发布 / 进行中流转）。
 * <b>绝不包含</b> password、verifyCode、status、campusEmail、authPending、studentNo 原值等字段。
 */
public record UserProfileVO(
        String nickname,
        String realName,
        String studentNo,
        String college,
        String campus,
        String contact,
        String role,
        Integer authStatus,
        Integer creditScore,
        String creditLevel,
        Long onSaleCount,
        Long ongoingOrderCount
) {
}
