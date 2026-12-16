package com.csu.loop.vo;

import java.time.LocalDateTime;

/**
 * 流转单详情脱敏 VO（B13：严禁包含 verifyCode 核销令牌）
 */
public class OrderDetailVO extends OrderSummaryVO {

    private Long fromUserId;
    private Long toUserId;
    /** 当前请求者在本单中的角色：from / to / provider / admin（前端按钮可见性只依赖它） */
    private String actorRole;
    private LocalDateTime appointTime;
    private String appointPlace;
    private Integer appointVersion;
    private LocalDateTime finishTime;
    private Long serviceProviderId;
    private Integer serviceProgress;
    private String serviceTerms;
    private LocalDateTime serviceDue;
    private String serviceDelivery;
    private String closeReason;

    public Long getFromUserId() {
        return fromUserId;
    }

    public void setFromUserId(Long fromUserId) {
        this.fromUserId = fromUserId;
    }

    public Long getToUserId() {
        return toUserId;
    }

    public void setToUserId(Long toUserId) {
        this.toUserId = toUserId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    public LocalDateTime getAppointTime() {
        return appointTime;
    }

    public void setAppointTime(LocalDateTime appointTime) {
        this.appointTime = appointTime;
    }

    public String getAppointPlace() {
        return appointPlace;
    }

    public void setAppointPlace(String appointPlace) {
        this.appointPlace = appointPlace;
    }

    public Integer getAppointVersion() {
        return appointVersion;
    }

    public void setAppointVersion(Integer appointVersion) {
        this.appointVersion = appointVersion;
    }

    public LocalDateTime getFinishTime() {
        return finishTime;
    }

    public void setFinishTime(LocalDateTime finishTime) {
        this.finishTime = finishTime;
    }

    public Long getServiceProviderId() {
        return serviceProviderId;
    }

    public void setServiceProviderId(Long serviceProviderId) {
        this.serviceProviderId = serviceProviderId;
    }

    public Integer getServiceProgress() {
        return serviceProgress;
    }

    public void setServiceProgress(Integer serviceProgress) {
        this.serviceProgress = serviceProgress;
    }

    public String getServiceTerms() {
        return serviceTerms;
    }

    public void setServiceTerms(String serviceTerms) {
        this.serviceTerms = serviceTerms;
    }

    public LocalDateTime getServiceDue() {
        return serviceDue;
    }

    public void setServiceDue(LocalDateTime serviceDue) {
        this.serviceDue = serviceDue;
    }

    public String getServiceDelivery() {
        return serviceDelivery;
    }

    public void setServiceDelivery(String serviceDelivery) {
        this.serviceDelivery = serviceDelivery;
    }

    public String getCloseReason() {
        return closeReason;
    }

    public void setCloseReason(String closeReason) {
        this.closeReason = closeReason;
    }
}
