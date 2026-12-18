package com.csu.loop.vo;

/**
 * B17 发起邀约 / X16 答复邀约结果视图
 */
public class SkillInviteResultVO {

    private Long notifyId;
    private String decision;

    public SkillInviteResultVO() {
    }

    public SkillInviteResultVO(Long notifyId, String decision) {
        this.notifyId = notifyId;
        this.decision = decision;
    }

    public Long getNotifyId() {
        return notifyId;
    }

    public void setNotifyId(Long notifyId) {
        this.notifyId = notifyId;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }
}
