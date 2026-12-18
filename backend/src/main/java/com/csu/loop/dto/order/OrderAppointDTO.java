package com.csu.loop.dto.order;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * B29 提交预约 / 改约入参 DTO。
 *
 * <p>契约真源：{@code docs/03-设计/03-01_..._概要设计_V1.5.docx} 第四章 B29
 * （入参 {@code orderId, appointTime, appointPlace, expectedVersion}）。</p>
 *
 * <p>{@code appointTime} 以字符串接收并按 {@code yyyy-MM-dd HH:mm:ss}（Asia/Shanghai）落库：
 * 与 {@code serviceDue} 的线格式保持一致，避免 {@code LocalDateTime} 默认 ISO 解析把契约格式判成 400。
 * 同时宽容接受 ISO-8601 与分钟精度（解析在 Service 内完成，格式不合法统一 1001）。</p>
 */
public class OrderAppointDTO {

    @NotNull(message = "流转单编号不能为空")
    private Long orderId;

    /** 面交时间：契约格式 yyyy-MM-dd HH:mm:ss，须为 09:00～21:00 的整点或半点且晚于当前时间。 */
    @NotBlank(message = "预约面交时间不能为空")
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}(:\\d{2})?$",
            message = "预约面交时间格式应为 yyyy-MM-dd HH:mm:ss")
    private String appointTime;

    /** 校内公共自提点：schema 为 varchar(50)。 */
    @NotBlank(message = "预约面交地点不能为空")
    @Size(max = 50, message = "预约面交地点不能超过 50 字")
    private String appointPlace;

    /** 当前有效预约版本（乐观锁）：与库中 appoint_version 不一致即 2017。 */
    @NotNull(message = "预约版本号不能为空")
    @Min(value = 0, message = "预约版本号不合法")
    private Integer expectedVersion;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getAppointTime() {
        return appointTime;
    }

    public void setAppointTime(String appointTime) {
        this.appointTime = appointTime;
    }

    public String getAppointPlace() {
        return appointPlace;
    }

    public void setAppointPlace(String appointPlace) {
        this.appointPlace = appointPlace;
    }

    public Integer getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Integer expectedVersion) {
        this.expectedVersion = expectedVersion;
    }
}
