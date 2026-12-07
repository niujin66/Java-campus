package com.csu.loop.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "请输入账号")
        @Size(min = 3, max = 30, message = "账号长度应为 3～30 位")
        String username,
        @NotBlank(message = "请输入密码")
        @Size(min = 6, max = 20, message = "密码长度应为 6～20 位")
        String password,
        String role,
        boolean remember
) {}
