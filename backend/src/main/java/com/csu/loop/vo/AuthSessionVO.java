package com.csu.loop.vo;

public record AuthSessionVO(Long userId, String userName, String realName, String role,
                            String campus, Integer creditScore, Integer authStatus,
                            boolean authPending, String redirect, String csrfToken) {}
