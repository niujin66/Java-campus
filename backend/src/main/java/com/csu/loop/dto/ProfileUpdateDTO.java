package com.csu.loop.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * B45 {@code POST /api/user/profile/update} 入参。
 *
 * <p><b>严格白名单</b>：只有 realName / college / campus / contact 四个字段。
 * role、creditScore、authStatus、studentNo、status、userId 等字段即使随请求体传入，
 * 也会被 Jackson 的 {@code ignoreUnknown} 直接丢弃，不会进入业务对象，更不会写进 SQL。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProfileUpdateDTO(
        @NotBlank(message = "请输入真实姓名")
        @Size(max = 50, message = "真实姓名最多 50 字")
        String realName,
        @NotBlank(message = "请输入学院")
        @Size(max = 50, message = "学院最多 50 字")
        String college,
        @NotBlank(message = "请选择校区")
        @Size(max = 30, message = "校区最多 30 字")
        String campus,
        @NotBlank(message = "请输入联系方式")
        @Size(max = 100, message = "联系方式最多 100 字")
        String contact
) {
}
