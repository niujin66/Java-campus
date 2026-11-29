package com.csu.loop.exception;

/**
 * 冻结版全站 25 个统一业务错误码与 HTTP 状态码映射（对齐 DDD V1.5）
 */
public enum ErrorCode {

    OK(0, 200, "ok"),
    PARAM_ERROR(1001, 400, "参数错误"),
    UNAUTHORIZED(1002, 401, "请先登录校园平台"),
    FORBIDDEN(1003, 403, "无权限访问该资源"),
    LOGIN_FAILED(1004, 401, "账号或密码错误"),
    ACCOUNT_DISABLED(1005, 403, "账号已停用"),

    IMAGE_EXCEEDED(2001, 400, "图片数量或大小超出限制"),
    PRICE_INVALID(2002, 400, "价格不合法或超出同类均价三倍"),
    QUOTA_EXCEEDED(2003, 400, "待审及在售物品已达 10 件上限"),
    ITEM_LOCKED(2004, 409, "物品已被他人抢先占用"),
    STATUS_NOT_ALLOWED(2005, 409, "当前业务状态不允许该操作"),
    SKILL_LIMIT(2006, 400, "同方向有效技能已达 3 条上限"),
    SELF_INVITE(2007, 400, "不能向自己发起技能邀约"),
    DONATION_NOT_ALLOWED(2008, 400, "物品当前状态不允许捐赠"),
    DUPLICATE_REVIEW(2009, 409, "该流转单已完成评价"),
    REVIEW_EXPIRED(2010, 400, "已超过 7 天履约评价期限"),
    VERIFY_CODE_INVALID(2011, 400, "核销码无效、已过期或已因改约作废"),
    ORDER_TIMEOUT_CLOSED(2012, 409, "流转单已超时关闭"),
    OLD_PASSWORD_ERROR(2013, 400, "原密码校验失败"),
    ACTIVITY_FULL(2014, 409, "活动名额已满"),
    ACTIVITY_JOINED(2015, 409, "请勿重复报名同一活动"),
    URGENT_EXPIRED(2016, 409, "加急需求已过截止时间"),
    VERSION_CONFLICT(2017, 409, "数据版本已变化，请刷新后重试"),

    SYSTEM_ERROR(3001, 500, "系统繁忙，请稍后重试"),
    DEPENDENCY_UNAVAILABLE(3002, 500, "外部服务暂不可用，请稍后重试");

    private final int code;
    private final int httpStatus;
    private final String defaultMsg;

    ErrorCode(int code, int httpStatus, String defaultMsg) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMsg = defaultMsg;
    }

    public int getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMsg() {
        return defaultMsg;
    }
}
