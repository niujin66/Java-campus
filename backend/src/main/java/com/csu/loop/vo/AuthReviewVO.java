package com.csu.loop.vo;

import java.time.LocalDateTime;

public record AuthReviewVO(Long userId, String userName, String realName, String studentNo,
                           String campusEmail, String campus, Integer authStatus, boolean authPending,
                           LocalDateTime submittedAt) {}
