package com.csu.loop.vo;

/**
 * 接收捐赠社团选项视图
 */
public class ClubOptionVO {

    private Long clubId;
    private String clubName;
    private String campus;

    public ClubOptionVO() {
    }

    public ClubOptionVO(Long clubId, String clubName, String campus) {
        this.clubId = clubId;
        this.clubName = clubName;
        this.campus = campus;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public String getClubName() {
        return clubName;
    }

    public void setClubName(String clubName) {
        this.clubName = clubName;
    }

    public String getCampus() {
        return campus;
    }

    public void setCampus(String campus) {
        this.campus = campus;
    }
}
