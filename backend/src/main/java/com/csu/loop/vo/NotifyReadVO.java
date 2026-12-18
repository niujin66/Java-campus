package com.csu.loop.vo;

/**
 * B33 单条已读出参（概要设计：{@code notifyId, isRead}）。
 */
public record NotifyReadVO(Long notifyId, Integer isRead) {
}
