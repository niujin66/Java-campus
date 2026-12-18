package com.csu.loop.dto.notify;

import jakarta.validation.constraints.NotNull;

/**
 * B33 单条已读入参 DTO。
 *
 * <p>契约真源：概要设计 V1.5 第四章 B33（入参 {@code notifyId}）。
 * 归属校验不在入参里做——接口只认 {@code id + 当前会话 userId}，越权与他人记录一律 1003。</p>
 */
public class NotifyReadDTO {

    @NotNull(message = "通知编号不能为空")
    private Long notifyId;

    public Long getNotifyId() {
        return notifyId;
    }

    public void setNotifyId(Long notifyId) {
        this.notifyId = notifyId;
    }
}
