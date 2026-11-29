package com.csu.loop.entity;

import java.time.LocalDateTime;

/**
 * 对应数据表 user
 */
public class User {

    private Long id;

    private String username;

    private String password;

    private String realName;

    private String role;

    private String studentNo;

    private String college;

    private String campus;

    private Integer creditScore;

    private Integer authStatus;

    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String contact;

    private String campusEmail;

    private Integer authPending;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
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

    public String getStudentNo() {
        return studentNo;
    }

    public void setStudentNo(String studentNo) {
        this.studentNo = studentNo;
    }

    public String getCollege() {
        return college;
    }

    public void setCollege(String college) {
        this.college = college;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }

    public Integer getCreditScore() {
        return creditScore;
    }

    public void setCreditScore(Integer creditScore) {
        this.creditScore = creditScore;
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

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getCampusEmail() {
        return campusEmail;
    }

    public void setCampusEmail(String campusEmail) {
        this.campusEmail = campusEmail;
    }

    public Integer getAuthPending() {
        return authPending;
    }

    public void setAuthPending(Integer authPending) {
        this.authPending = authPending;
    }

    @Override
    public String toString() {
        return "User{" +
                "id=" + id + ", " +
                "username=" + username + ", " +
                "password=" + password + ", " +
                "realName=" + realName + ", " +
                "role=" + role + ", " +
                "studentNo=" + studentNo + ", " +
                "college=" + college + ", " +
                "campus=" + campus + ", " +
                "creditScore=" + creditScore + ", " +
                "authStatus=" + authStatus + ", " +
                "status=" + status + ", " +
                "createTime=" + createTime + ", " +
                "updateTime=" + updateTime + ", " +
                "contact=" + contact + ", " +
                "campusEmail=" + campusEmail + ", " +
                "authPending=" + authPending +
                "};";
    }
}
