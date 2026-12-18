package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * B31 核销码与二维码出参 VO（契约出参 {@code verifyCode, qrImageUrl, appointVersion, expiresAt}）。
 *
 * <p><b>本 VO 是全站唯一允许回传核销令牌的出口</b>：仅本单双方可取（第三人 1003），
 * 严禁并入 {@code OrderDetailVO}，也严禁写入操作日志与审计日志。</p>
 */
public class OrderQrCodeVO {

    private Long orderId;

    /** 当前版本核销令牌（32 位十六进制），改约即整体替换、旧令牌立即失效。 */
    private String verifyCode;

    /** 二维码图片：data:image/png;base64,...（载荷见 VerifyCodeUtil#qrPayload）。 */
    private String qrImageUrl;

    /** 当前有效预约版本（如 2 表示 V2）。 */
    private Integer appointVersion;

    /** 当前令牌有效期 = 预约面交时间 + 24 小时。 */
    private LocalDateTime expiresAt;

    private LocalDateTime appointTime;

    private String appointPlace;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getVerifyCode() {
        return verifyCode;
    }

    public void setVerifyCode(String verifyCode) {
        this.verifyCode = verifyCode;
    }

    public String getQrImageUrl() {
        return qrImageUrl;
    }

    public void setQrImageUrl(String qrImageUrl) {
        this.qrImageUrl = qrImageUrl;
    }

    public Integer getAppointVersion() {
        return appointVersion;
    }

    public void setAppointVersion(Integer appointVersion) {
        this.appointVersion = appointVersion;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getAppointTime() {
        return appointTime;
    }

    public void setAppointTime(LocalDateTime appointTime) {
        this.appointTime = appointTime;
    }

    public String getAppointPlace() {
        return appointPlace;
    }

    public void setAppointPlace(String appointPlace) {
        this.appointPlace = appointPlace;
    }
}
