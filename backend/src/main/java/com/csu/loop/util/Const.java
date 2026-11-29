package com.csu.loop.util;

/**
 * 全站会话与角色常量
 */
public final class Const {

    private Const() {
    }

    public static final String SESSION_USER = "LOGIN_USER";
    public static final String SESSION_CSRF = "CSRF_TOKEN";
    public static final String CSRF_HEADER = "X-CSRF-TOKEN";

    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_CLUB = "club";
    public static final String ROLE_STUDENT = "student";
}
