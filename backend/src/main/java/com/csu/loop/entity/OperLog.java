package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 oper_log
 */
public class OperLog {

    private Long id;

    private Long userId;

    private String userName;

    private String role;

    private String operType;

    private String operDesc;

    private LocalDateTime operTime;

    private String ipAddress;

    private Integer durationMs;

    private Integer resultCode;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getOperType() {
        return operType;
    }

    public void setOperType(String operType) {
        this.operType = operType;
    }

    public String getOperDesc() {
        return operDesc;
    }

    public void setOperDesc(String operDesc) {
        this.operDesc = operDesc;
    }

    public LocalDateTime getOperTime() {
        return operTime;
    }

    public void setOperTime(LocalDateTime operTime) {
        this.operTime = operTime;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public Integer getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Integer durationMs) {
        this.durationMs = durationMs;
    }

    public Integer getResultCode() {
        return resultCode;
    }

    public void setResultCode(Integer resultCode) {
        this.resultCode = resultCode;
    }

    @Override
    public String toString() {
        return "OperLog{" +
                "id=" + id + ", " +
                "userId=" + userId + ", " +
                "userName=" + userName + ", " +
                "role=" + role + ", " +
                "operType=" + operType + ", " +
                "operDesc=" + operDesc + ", " +
                "operTime=" + operTime + ", " +
                "ipAddress=" + ipAddress + ", " +
                "durationMs=" + durationMs + ", " +
                "resultCode=" + resultCode +
                "};";
    }
}
