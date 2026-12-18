package com.csu.loop.vo;

/**
 * 技能发布配额信息。
 */
public class SkillQuotaVO {

    private int offerUsed;

    private int offerLimit;

    private int wantedUsed;

    private int wantedLimit;

    public SkillQuotaVO() {
    }

    public SkillQuotaVO(int offerUsed, int offerLimit, int wantedUsed, int wantedLimit) {
        this.offerUsed = offerUsed;
        this.offerLimit = offerLimit;
        this.wantedUsed = wantedUsed;
        this.wantedLimit = wantedLimit;
    }

    public int getOfferUsed() {
        return offerUsed;
    }

    public void setOfferUsed(int offerUsed) {
        this.offerUsed = offerUsed;
    }

    public int getOfferLimit() {
        return offerLimit;
    }

    public void setOfferLimit(int offerLimit) {
        this.offerLimit = offerLimit;
    }

    public int getWantedUsed() {
        return wantedUsed;
    }

    public void setWantedUsed(int wantedUsed) {
        this.wantedUsed = wantedUsed;
    }

    public int getWantedLimit() {
        return wantedLimit;
    }

    public void setWantedLimit(int wantedLimit) {
        this.wantedLimit = wantedLimit;
    }
}
