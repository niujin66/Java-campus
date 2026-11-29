package com.csu.loop.vo;

import java.io.Serializable;

/**
 * 会话存储的最小脱敏登录用户对象（绝不包含密码）
 */
public class SessionUser implements Serializable {

    private Long userId;
    private String username;
    private String realName;
    private String role;
    private String campus;
    private Integer authStatus;
    private Integer status;

    public SessionUser() {
    }

    public SessionUser(Long userId, String username, String realName, String role,
                       String campus, Integer authStatus, Integer status) {
        this.userId = userId;
        this.username = username;
        this.realName = realName;
        this.role = role;
        this.campus = campus;
        this.authStatus = authStatus;
        this.status = status;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public Integer getAuthStatus() {
        return authStatus;
    }

    public void setAuthStatus(Integer authStatus) {
        this.authStatus = authStatus;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
