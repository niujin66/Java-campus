package com.csu.loop.vo;

/**
 * B17/X16 技能邀约与答复结果。
 */
public class InviteVO {

    private Long notifyId;

    private String decision;

    public InviteVO() {
    }

    public InviteVO(Long notifyId, String decision) {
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
