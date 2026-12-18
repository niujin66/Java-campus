package com.csu.loop.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * B44 {@code POST /api/user/password} 入参。
 *
 * <p>newPassword 长度 6～20；两次新密码是否一致由 Service 校验（不一致返回 1001）。
 * 额外字段（如 userId）一律在 Jackson 层忽略，改密接口的 userId 只取会话主体。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PasswordDTO(
        @NotBlank(message = "请输入原密码")
        String oldPassword,
        @NotBlank(message = "请输入新密码")
        @Size(min = 6, max = 20, message = "新密码长度应为 6～20 位")
        String newPassword,
        @NotBlank(message = "请再次输入新密码")
        String confirmPassword
) {
}
