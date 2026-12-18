package com.csu.loop.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class CampusAuthRequest {

    private static final String STUDENT_NO = "[0-9]{3,20}";
    private static final String CAMPUS_EMAIL = "[A-Za-z0-9._+-]+@csu[.]edu[.]cn";

    private CampusAuthRequest() {}

    public record SendCode(
            @NotBlank @Pattern(regexp = STUDENT_NO, message = "学号应为 3～20 位数字") String studentNo,
            @NotBlank @Size(max = 100) @Email
            @Pattern(regexp = CAMPUS_EMAIL, flags = Pattern.Flag.CASE_INSENSITIVE,
                    message = "请使用 @csu.edu.cn 校园邮箱") String campusEmail
    ) {}

    public record Verify(
            @NotBlank @Pattern(regexp = STUDENT_NO, message = "学号应为 3～20 位数字") String studentNo,
            @NotBlank @Size(max = 100) @Email
            @Pattern(regexp = CAMPUS_EMAIL, flags = Pattern.Flag.CASE_INSENSITIVE,
                    message = "请使用 @csu.edu.cn 校园邮箱") String campusEmail,
            @NotBlank @Pattern(regexp = "[0-9]{6}", message = "请输入 6 位验证码") String code
    ) {}

    public record Review(
            @NotNull @Positive Long userId,
            @NotNull Boolean pass,
            @Size(max = 255, message = "审核意见最多 255 字") String remark
    ) {}
}
